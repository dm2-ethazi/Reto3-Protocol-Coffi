"""ServicioAnr1: exporta, verifica y restaura el snapshot ANR1 v2 (contrato §4.5, #14).

El servicio no conoce HTTP. Recibe fuentes que saben producir entradas (CSV por tabla
desde PostgreSQL, XML de BaseX, ficheros de data/media) y las empaqueta con el
escritor de `app.repositories.anr1`. El snapshot es un artefacto de recuperación: la
API sigue leyendo PostgreSQL, BaseX y data/media, y si discrepan manda la base.
"""

from __future__ import annotations

import logging
import os
import re
import secrets
import shutil
import sys
import threading
from collections.abc import Callable, Iterator, Sequence
from contextlib import AbstractContextManager, contextmanager
from dataclasses import dataclass
from datetime import UTC, datetime
from pathlib import Path
from typing import Final, Protocol

from pydantic import ValidationError

from app.core.config import Settings
from app.core.errors import (
    BinaryCorruptedError,
    SnapshotInProgressError,
    SnapshotNotFoundError,
)
from app.models.snapshot import (
    PATRON_SNAPSHOT_ID,
    EstadoSnapshot,
    ItemSnapshot,
    ResumenRestauracion,
    ResumenSnapshot,
)
from app.models.trace import LayerTrace
from app.repositories.anr1 import (
    RUTA_MANIFIESTO,
    EntradaIndice,
    EscritorAnr1,
    LectorAnr1,
    TipoEntrada,
)

logger = logging.getLogger("anuario.anr1")

PATRON_ID: Final[re.Pattern[str]] = re.compile(PATRON_SNAPSHOT_ID)
EXTENSION: Final[str] = ".anr"


@dataclass(frozen=True)
class EntradaFuente:
    """Algo que se puede empaquetar: ruta dentro del snapshot, tipo y sus bytes."""

    ruta: str
    tipo: TipoEntrada
    bloques: Callable[[], Iterator[bytes]]


class FuenteSnapshot(Protocol):
    """Una capa que aporta entradas al snapshot."""

    nombre: str
    es_medio: bool

    def entradas(self) -> Iterator[EntradaFuente]:
        """Entradas que esta capa aporta al snapshot, en orden estable."""
        ...


def _leer_fichero(ruta: Path) -> Callable[[], Iterator[bytes]]:
    """Devuelve una función que reabre el fichero: el snapshot lo lee una sola vez."""

    def bloques() -> Iterator[bytes]:
        """Trocea el fichero en bloques de 1 MiB al leerlo, sin cargarlo entero."""

        with ruta.open("rb") as fichero:
            while bloque := fichero.read(1024 * 1024):
                yield bloque

    return bloques


class FuenteMedios:
    """Ficheros de data/media (retratos y vídeos); se omiten con `sin medios`.

    No sigue enlaces simbólicos ni empaqueta temporales (ficheros que empiezan por
    punto), que son las subidas a medias que publica `os.replace`.
    """

    nombre = "medios"
    es_medio = True

    def __init__(self, raiz: Path) -> None:
        """Guarda la raíz de medios; si no existe, la fuente no aporta entradas."""

        self._raiz = raiz

    def entradas(self) -> Iterator[EntradaFuente]:
        """Un `EntradaFuente` por fichero de medios, en orden de ruta."""

        if not self._raiz.is_dir():
            return
        for ruta in sorted(self._raiz.rglob("*")):
            relativa = ruta.relative_to(self._raiz)
            if ruta.is_symlink() or not ruta.is_file():
                continue
            if any(parte.startswith(".") for parte in relativa.parts):
                continue
            yield EntradaFuente(
                f"media/{relativa.as_posix()}", TipoEntrada.MEDIO, _leer_fichero(ruta)
            )


class CopiaPostgres(Protocol):
    """Lo mínimo para volcar una tabla: COPY … TO STDOUT por bloques."""

    def copiar(self, sentencia: str) -> AbstractContextManager[Iterator[bytes]]:
        """Ejecuta un COPY … TO STDOUT y entrega los bloques mientras se leen."""
        ...


# Orden de carga en una base limpia: primero lo que otros referencian.
TABLAS: Final[tuple[str, ...]] = ("casa", "importacion", "personaje", "medio")


class FuentePostgres:
    """Un CSV por tabla con COPY: UTF-8, cabecera, RFC 4180 y `\\N` para NULL.

    Es el mismo formato que acepta COPY … FROM, así que restaurar en una base limpia
    no necesita convertir nada. Los nombres de tabla son una lista cerrada.
    """

    nombre = "postgresql"
    es_medio = False

    def __init__(self, copia: CopiaPostgres, tablas: Sequence[str] = TABLAS) -> None:
        """Solo admite las tablas de `TABLAS`: la lista cerrada evita inyectar SQL."""

        desconocidas = set(tablas) - set(TABLAS)
        if desconocidas:
            raise ValueError(f"Tablas no permitidas: {sorted(desconocidas)}")
        self._copia = copia
        self._tablas = tuple(tablas)

    def entradas(self) -> Iterator[EntradaFuente]:
        """Un CSV por tabla, en el orden de carga de `TABLAS`."""

        for tabla in self._tablas:
            yield EntradaFuente(f"csv/{tabla}.csv", TipoEntrada.CSV, self._volcar(tabla))

    def _volcar(self, tabla: str) -> Callable[[], Iterator[bytes]]:
        """Sentencia COPY lista para reintentarse y el flujo que la abre al leerla."""

        sentencia = (
            f"COPY {tabla} TO STDOUT WITH (FORMAT csv, HEADER true, NULL '\\N', ENCODING 'UTF8')"
        )

        def bloques() -> Iterator[bytes]:
            """Abre el COPY y entrega sus bloques; el contexto lo cierra todo."""

            with self._copia.copiar(sentencia) as flujo:
                yield from flujo

        return bloques


class CopiaPsycopg:
    """Adaptador real de `CopiaPostgres` sobre psycopg 3."""

    def __init__(self, dsn: str) -> None:
        """Solo guarda el DSN: la conexión se abre al volcar cada tabla."""

        self._dsn = dsn

    @contextmanager
    def copiar(self, sentencia: str) -> Iterator[Iterator[bytes]]:  # pragma: no cover - BD real
        """COPY real: conexión, cursor y flujo se cierran juntos al salir del contexto."""

        import psycopg

        with (
            psycopg.connect(self._dsn) as conexion,
            conexion.cursor() as cursor,
            cursor.copy(sentencia) as copia,
        ):
            yield (bytes(bloque) for bloque in copia)


class _Cerrojo:
    """Escritor único entre hilos y procesos (fcntl en Linux, msvcrt en Windows)."""

    def __init__(self, ruta: Path) -> None:
        """Un cerrojo por proceso más el bloqueo del sistema sobre un fichero."""

        self._ruta = ruta
        self._hilos = threading.Lock()

    def ocupado(self) -> bool:
        """Alguien está escribiendo o restaurando en este proceso."""

        return self._hilos.locked()

    @contextmanager
    def tomar(self) -> Iterator[None]:
        """Toma el cerrojo o falla con 409: nunca se espera, se rechaza el segundo trabajo."""

        if not self._hilos.acquire(blocking=False):
            raise SnapshotInProgressError()
        try:
            self._ruta.parent.mkdir(parents=True, exist_ok=True)
            with self._ruta.open("a+b") as fichero:
                _bloquear(fichero.fileno())
                try:
                    yield
                finally:
                    _desbloquear(fichero.fileno())
        finally:
            self._hilos.release()


if sys.platform == "win32":  # pragma: no cover - el contenedor de la API es Linux
    import msvcrt

    def _bloquear(descriptor: int) -> None:
        """Bloqueo no bloqueante de Windows sobre el fichero de cerrojo."""

        try:
            msvcrt.locking(descriptor, msvcrt.LK_NBLCK, 1)
        except OSError as exc:
            raise SnapshotInProgressError() from exc

    def _desbloquear(descriptor: int) -> None:
        """Libera el bloqueo de Windows."""

        msvcrt.locking(descriptor, msvcrt.LK_UNLCK, 1)

else:
    import fcntl

    def _bloquear(descriptor: int) -> None:
        """Bloqueo exclusivo no bloqueante con `flock` (Linux)."""

        try:
            fcntl.flock(descriptor, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except OSError as exc:
            raise SnapshotInProgressError() from exc

    def _desbloquear(descriptor: int) -> None:
        """Libera el bloqueo de `flock`."""

        fcntl.flock(descriptor, fcntl.LOCK_UN)


def nuevo_id(ahora: datetime | None = None) -> str:
    """Id ordenable en el tiempo: fecha UTC compacta y seis hex al azar."""

    momento = (ahora or datetime.now(UTC)).astimezone(UTC)
    return f"{momento:%Y%m%dT%H%M%SZ}-{secrets.token_hex(3)}"


class ServicioAnr1:
    """Orquesta las fuentes y el formato; guarda los snapshots en data/anr1."""

    def __init__(
        self,
        directorio: Path,
        restaurados: Path,
        fuentes: Sequence[FuenteSnapshot],
        version_app: str = "0.0.0",
    ) -> None:
        """Guarda directorios, fuentes y versión; el cerrojo vive junto a los snapshots."""

        self._dir = directorio
        self._restaurados = restaurados
        self._fuentes = tuple(fuentes)
        self._version_app = version_app
        self._cerrojo = _Cerrojo(directorio / ".lock")

    # --- Rutas y estado -------------------------------------------------------------

    def ruta(self, snapshot_id: str) -> Path:
        """Ruta del snapshot; el id se valida con un patrón cerrado, nunca texto libre."""

        if not PATRON_ID.fullmatch(snapshot_id):
            raise SnapshotNotFoundError(f"Identificador de snapshot no válido: {snapshot_id!r}")
        return self._dir / f"{snapshot_id}{EXTENSION}"

    def existente(self, snapshot_id: str) -> Path:
        """Ruta del snapshot o 404 si no está en disco."""

        ruta = self.ruta(snapshot_id)
        if ruta.is_symlink() or not ruta.is_file():
            raise SnapshotNotFoundError(f"No existe el snapshot '{snapshot_id}'")
        return ruta

    def ultimo(self) -> Path | None:
        """El snapshot más reciente (los ids empiezan por la fecha UTC)."""

        if not self._dir.is_dir():
            return None
        candidatos = sorted(
            ruta
            for ruta in self._dir.glob(f"*{EXTENSION}")
            if PATRON_ID.fullmatch(ruta.stem) and ruta.is_file() and not ruta.is_symlink()
        )
        return candidatos[-1] if candidatos else None

    def ocupado(self) -> bool:
        """Hay un snapshot escribiéndose o restaurándose en este proceso."""

        return self._cerrojo.ocupado()

    def _ruta_estado(self, snapshot_id: str, modo: str) -> Path:
        """El estado se guarda al lado del snapshot, con el modo en la extensión."""

        if modo not in ("export", "verify", "restore"):
            raise SnapshotNotFoundError("Modo de snapshot no válido")
        return self.ruta(snapshot_id).with_suffix(f".{modo}.json")

    def estado(self, snapshot_id: str, modo: str = "export") -> EstadoSnapshot:
        """Estado persistido de ese snapshot o 404 si no se registró."""

        ruta = self._ruta_estado(snapshot_id, modo)
        if ruta.is_symlink() or not ruta.is_file():
            raise SnapshotNotFoundError(f"No existe el snapshot '{snapshot_id}'")
        try:
            estado = EstadoSnapshot.model_validate_json(ruta.read_bytes())
        except (ValidationError, OSError) as exc:
            raise BinaryCorruptedError("Estado del snapshot ilegible") from exc
        if estado.snapshot_id != snapshot_id or estado.modo != modo:
            raise BinaryCorruptedError("Estado del snapshot inconsistente")
        return estado

    def listar(self) -> list[ItemSnapshot]:
        """Incluye exportaciones registradas y copias publicadas sin estado."""
        ids = {
            ruta.name.removesuffix(sufijo)
            for sufijo in (EXTENSION, ".export.json")
            for ruta in self._dir.glob(f"*{sufijo}")
            if ruta.is_file() and not ruta.is_symlink()
        }
        items: list[ItemSnapshot] = []
        for snapshot_id in ids:
            if not PATRON_ID.fullmatch(snapshot_id):
                continue
            try:
                creado = datetime.strptime(snapshot_id.split("-")[0], "%Y%m%dT%H%M%SZ")
            except ValueError:
                continue
            item = ItemSnapshot(
                snapshot_id=snapshot_id, creado_en=creado.replace(tzinfo=UTC), estado="ok"
            )
            try:
                estado = self.estado(snapshot_id)
            except (SnapshotNotFoundError, BinaryCorruptedError):
                estado = None
            if estado is not None:
                item.estado = estado.estado
                item.error = estado.error
            try:
                ruta = self.existente(snapshot_id)
                item.bytes = ruta.stat().st_size
                resumen = estado.resumen if estado else None
                if not isinstance(resumen, ResumenSnapshot):
                    with LectorAnr1(ruta) as lector:
                        resumen = resumen_snapshot(snapshot_id, lector)
                item.entradas = resumen.entradas
                item.incluye_medios = resumen.incluye_medios
                item.sha256_conjunto = resumen.sha256_conjunto
            except SnapshotNotFoundError:
                if item.estado == "ok":
                    item.estado, item.error = "error", "SNAPSHOT_NOT_FOUND"
            except (BinaryCorruptedError, OSError):
                item.estado, item.error = "error", "BINARY_CORRUPTED"
            items.append(item)
        return sorted(items, key=lambda item: (item.creado_en, item.snapshot_id), reverse=True)

    def registrar_estado(self, estado: EstadoSnapshot) -> None:
        """Escribe el estado de forma atómica para poder consultarlo después."""

        ruta = self._ruta_estado(estado.snapshot_id, estado.modo)
        ruta.parent.mkdir(parents=True, exist_ok=True)
        temporal = ruta.with_name(f".{ruta.name}.tmp")
        temporal.write_text(estado.model_dump_json(indent=2), encoding="utf-8")
        os.replace(temporal, ruta)

    # --- Operaciones ----------------------------------------------------------------

    def exportar(self, snapshot_id: str, *, incluir_medios: bool = True) -> ResumenSnapshot:
        """Empaqueta todas las fuentes en `<id>.anr`; o se publica entero o nada."""

        destino = self.ruta(snapshot_id)
        inicio = datetime.now(UTC)
        with self._cerrojo.tomar(), EscritorAnr1(destino, incluye_medios=incluir_medios) as esc:
            for fuente in self._fuentes:
                if fuente.es_medio and not incluir_medios:
                    continue
                for entrada in fuente.entradas():
                    esc.agregar(entrada.ruta, entrada.tipo, entrada.bloques())
            contenido = esc.entradas
            esc.cerrar(
                {
                    "formato": "ANR1",
                    "version": 2,
                    "snapshot_id": snapshot_id,
                    "creado_en": inicio.isoformat(),
                    "version_app": self._version_app,
                    "fuentes": [f.nombre for f in self._fuentes],
                    "tablas": [e.ruta for e in contenido if e.tipo is TipoEntrada.CSV],
                }
            )
        with LectorAnr1(destino) as lector:
            resumen = resumen_snapshot(snapshot_id, lector)
        logger.info(
            "anr1_exportado",
            extra={
                "snapshot_id": snapshot_id,
                "entradas": resumen.entradas,
                "bytes": resumen.bytes,
                "incluye_medios": resumen.incluye_medios,
            },
        )
        return resumen

    def verificar(self, snapshot_id: str) -> ResumenSnapshot:
        """Lee índice, cada entrada y el sha256 del conjunto; falla en la primera rota."""

        ruta = self.existente(snapshot_id)
        with LectorAnr1(ruta) as lector:
            erroneas = lector.verificar()
            if erroneas:
                logger.warning(
                    "anr1_corrupto", extra={"snapshot_id": snapshot_id, "entradas": erroneas}
                )
                raise BinaryCorruptedError(
                    f"Entradas dañadas en el snapshot: {', '.join(erroneas[:5])}"
                )
            return resumen_snapshot(snapshot_id, lector)

    def restaurar(self, snapshot_id: str) -> ResumenRestauracion:
        """Extrae el snapshot en data/restored/<id> tras verificarlo entero.

        Primero se comprueba todo (sin datos parciales), después se escribe en un
        directorio temporal y se publica con `os.replace`. Cada ruta se confina al
        directorio de destino; `..`, rutas absolutas y enlaces simbólicos se rechazan.
        """

        ruta = self.existente(snapshot_id)
        with self._cerrojo.tomar(), LectorAnr1(ruta) as lector:
            erroneas = lector.verificar()
            if erroneas:
                raise BinaryCorruptedError(
                    f"Entradas dañadas en el snapshot: {', '.join(erroneas[:5])}"
                )
            self._restaurados.mkdir(parents=True, exist_ok=True)
            if self._restaurados.is_symlink():
                raise BinaryCorruptedError("El directorio de restauración es un enlace")
            destino = self._restaurados / snapshot_id
            temporal = self._restaurados / f".{snapshot_id}.tmp"
            shutil.rmtree(temporal, ignore_errors=True)
            temporal.mkdir()
            try:
                for entrada in lector.entradas:
                    self._extraer(lector, entrada, temporal)
                if destino.exists():
                    shutil.rmtree(destino)
                os.replace(temporal, destino)
            except BaseException:
                shutil.rmtree(temporal, ignore_errors=True)
                raise
            manifiesto = lector.manifiesto()
        logger.info(
            "anr1_restaurado",
            extra={"snapshot_id": snapshot_id, "entradas": len(lector.entradas)},
        )
        return ResumenRestauracion(
            snapshot_id=snapshot_id,
            directorio=f"restored/{snapshot_id}",
            entradas=len(lector.entradas),
            tablas=[str(t) for t in manifiesto.get("tablas", [])],
        )

    def traza(self, slug: str) -> LayerTrace:
        """Presencia del personaje en el último snapshot: su XML o sus medios."""

        ultimo = self.ultimo()
        if ultimo is None:
            return LayerTrace(capa="anr1", presente=False)
        try:
            with LectorAnr1(ultimo) as lector:
                propias = [e for e in lector.entradas if _es_del_personaje(e.ruta, slug)]
        except BinaryCorruptedError:
            return LayerTrace(capa="anr1", presente=False)
        if not propias:
            return LayerTrace(capa="anr1", presente=False)
        principal = next((e for e in propias if e.tipo is TipoEntrada.XML), propias[0])
        return LayerTrace(
            capa="anr1",
            presente=True,
            checksum=f"sha256:{principal.sha256}",
            tamano=sum(e.longitud for e in propias),
        )

    # --- Auxiliares -----------------------------------------------------------------

    def _extraer(self, lector: LectorAnr1, entrada: EntradaIndice, raiz: Path) -> None:
        """Extrae una entrada sin salirse de `data/restored`: ni `..` ni enlaces simbólicos."""

        destino = (raiz / entrada.ruta).resolve()
        raiz_real = raiz.resolve()
        if not destino.is_relative_to(raiz_real) or destino == raiz_real:
            raise BinaryCorruptedError(f"Ruta fuera del destino: {entrada.ruta!r}")
        actual = raiz_real
        for parte in Path(entrada.ruta).parts[:-1]:
            actual = actual / parte
            if actual.is_symlink():
                raise BinaryCorruptedError(f"Enlace simbólico en la ruta: {entrada.ruta!r}")
            actual.mkdir(exist_ok=True)
        with destino.open("xb") as fichero:
            for bloque in lector.flujo(entrada):
                fichero.write(bloque)


def resumen_snapshot(snapshot_id: str, lector: LectorAnr1) -> ResumenSnapshot:
    """Resume el índice y el manifiesto sin leer el contenido de cada entrada."""
    manifiesto = lector.manifiesto()
    conteo: dict[str, int] = {}
    for entrada in lector.entradas:
        if entrada.ruta != RUTA_MANIFIESTO:
            clave = entrada.tipo.name.lower()
            conteo[clave] = conteo.get(clave, 0) + 1
    return ResumenSnapshot(
        snapshot_id=snapshot_id,
        entradas=len(lector.entradas),
        por_tipo=conteo,
        bytes=lector.tamano,
        incluye_medios=lector.cabecera.incluye_medios,
        sha256_conjunto=str(manifiesto.get("sha256_conjunto", "")),
    )


def _es_del_personaje(ruta: str, slug: str) -> bool:
    """¿La entrada del snapshot habla de este personaje? (XML, CSV de medios o media/)."""

    partes = ruta.split("/")
    if partes[0] == "xml":
        return partes[-1] == f"{slug}.xml"
    if partes[0] == "media":
        return len(partes) > 2 and partes[1] == slug
    return False


def crear_servicio_anr1(settings: Settings, otras: Sequence[FuenteSnapshot] = ()) -> ServicioAnr1:
    """Fuentes reales según la configuración: PostgreSQL si hay DSN, las que se pasen
    (BaseX, #12) y data/media al final."""

    fuentes: list[FuenteSnapshot] = []
    if settings.database_url:
        fuentes.append(FuentePostgres(CopiaPsycopg(settings.database_url)))
    fuentes.extend(otras)
    fuentes.append(FuenteMedios(settings.media_dir))
    return ServicioAnr1(
        settings.anr1_dir, settings.restored_dir, fuentes, version_app=settings.app_version
    )
