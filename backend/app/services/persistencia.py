"""ServicioPersistencia: verify, reconcile y rebuild (contrato §4.6 y §4.7, issue #15).

Una sola operación con tres modos para lo que pasa por fuera de la API (una edición en la
consola de BaseX, un documento borrado, un fichero copiado a mano):

- verify compara (slug, casa, potterdb_id) de las filas vivas con los documentos de BaseX,
  las marcas de los dos almacenes, la proyección `vivo`, cada medio con su fichero y el
  último snapshot ANR1 con su CRC. Informa y no corrige; los borrados no cuentan.
- reconcile crea el documento XML mínimo (sin datos locales) del slug vivo que no lo tiene,
  rellena la huella que le falta a un medio presente y recalcula `vivo`. Nunca adopta
  contenido en conflicto, nunca pisa un documento existente ni un campo marcado, respeta
  las lápidas y no borra nada.
- rebuild regenera el snapshot ANR1 desde PostgreSQL, BaseX y data/media con un índice
  nuevo y lo verifica. Nunca reescribe documentos ni filas.

El servicio no conoce HTTP: la ruta y la CLI ejecutan el mismo código.
"""

from __future__ import annotations

import hashlib
import logging
import os
from collections.abc import Callable, Iterator
from contextlib import AbstractContextManager, contextmanager
from dataclasses import dataclass
from datetime import UTC, datetime, timedelta
from pathlib import Path
from typing import Any, Protocol

from app.core.config import Settings
from app.core.errors import (
    AnuarioError,
    BinaryCorruptedError,
    HouseNotFoundError,
    PersistenceIncompleteError,
    PersistenceRunNotFoundError,
    XmlValidationFailedError,
)
from app.core.limpieza import vivo_de
from app.models.documento import CAMPOS_FUENTE_XML, DocumentoPersonaje
from app.models.persistencia import (
    EstadoRun,
    IdentidadFila,
    Incidencia,
    InformePersistencia,
    ModoPersistencia,
    Revisados,
)
from app.repositories.anr1 import LectorAnr1, TipoEntrada
from app.repositories.basex import RepositorioBaseX
from app.repositories.xml_documento import a_xml, coleccion_de, desde_xml, ruta_documento
from app.services.snapshots import PATRON_ID, ServicioAnr1, nuevo_id

logger = logging.getLogger("anuario.persistencia")


class FilasPersistencia(Protocol):
    """Lo que el mantenimiento necesita de PostgreSQL (RepositorioPostgres + commit)."""

    def identidades(self) -> list[IdentidadFila]:
        """Filas de `personaje`, borradas incluidas, con lo mínimo para comparar."""
        ...

    def todos_medios(self) -> list[dict[str, Any]]:
        """Filas de `medio` con su ruta, huella y tamaño declarados."""
        ...

    def actualizar_vivo(self, slug: str, vivo: bool | None) -> bool:
        """Recalcula la proyección `vivo`; devuelve si la fila existía."""
        ...

    def completar_medio(self, slug: str, tipo: str, *, sha256: str, bytes_: int) -> bool:
        """Rellena la huella y el tamaño de un medio que no los tenía."""
        ...

    def commit(self) -> None:
        """Confirma las correcciones de la ejecución."""
        ...


AbrirPostgres = Callable[[], AbstractContextManager[FilasPersistencia]]


@dataclass
class _Estado:
    """Lo leído de los tres almacenes en una pasada."""

    filas: dict[str, IdentidadFila]
    documentos: dict[str, list[tuple[str, DocumentoPersonaje | None]]]
    medios: list[dict[str, Any]]


def _sha256(ruta: Path) -> str:
    """sha256 de un fichero leído por bloques: un vídeo no se carga en memoria."""

    resumen = hashlib.sha256()
    with ruta.open("rb") as fichero:
        while bloque := fichero.read(1024 * 1024):
            resumen.update(bloque)
    return resumen.hexdigest()


class ServicioPersistencia:
    """Compara y repara las capas sin propagar datos copiados (no hay dos verdades)."""

    def __init__(
        self,
        *,
        basex: RepositorioBaseX | None,
        abrir_postgres: AbrirPostgres | None,
        anr1: ServicioAnr1,
        data_dir: Path,
        media_dir: Path,
        runs_dir: Path,
    ) -> None:
        """Guarda las capas y las rutas de trabajo; las conexiones se abren por ejecución."""

        self._basex = basex
        self._abrir = abrir_postgres
        self._anr1 = anr1
        self._data = data_dir
        self._media = media_dir
        self._runs = runs_dir

    # --- Precondiciones -------------------------------------------------------------

    def comprobar(self, modo: ModoPersistencia) -> None:
        """Lo que cada modo necesita configurado; si falta, 409 antes de aceptar el run."""

        if self._abrir is None:
            raise PersistenceIncompleteError(f"{modo} necesita PostgreSQL (DATABASE_URL)")
        if modo != "rebuild" and self._basex is None:
            raise PersistenceIncompleteError(f"{modo} necesita BaseX (BASEX_PASSWORD)")

    # --- Modos ----------------------------------------------------------------------

    def ejecutar(self, modo: ModoPersistencia) -> InformePersistencia:
        """Despacha al modo pedido: verify informa, reconcile corrige y rebuild indexa."""

        self.comprobar(modo)
        if modo == "verify":
            return self.verificar()
        if modo == "reconcile":
            return self.reconciliar()
        return self.reconstruir()

    def verificar(self) -> InformePersistencia:
        """Informa de cada diferencia entre filas, documentos, ficheros y snapshot."""

        with self._postgres() as pg:
            estado = self._leer(pg)
        informe = InformePersistencia(modo="verify")
        informe.revisados, informe.incidencias = self._comparar(estado)
        self._registrar(informe)
        return informe

    def reconciliar(self) -> InformePersistencia:
        """Crea lo que falta sin pisar nada y vuelve a comparar para informar lo pendiente."""

        assert self._basex is not None
        informe = InformePersistencia(modo="reconcile")
        with self._postgres() as pg:
            estado = self._leer(pg)
            _, incidencias = self._comparar(estado)
            for incidencia in incidencias:
                corregida = self._corregir(incidencia, estado, pg)
                if corregida is not None:
                    informe.corregidas.append(corregida)
            pg.commit()
            despues = self._leer(pg)
        informe.revisados, informe.incidencias = self._comparar(despues)
        self._registrar(informe)
        return informe

    def reconstruir(self) -> InformePersistencia:
        """rebuild: snapshot ANR1 nuevo desde las bases, con su índice, y verificado.

        Antes comprueba que el maestro está completo: sin filas vivas o sin las cuatro
        casas, el snapshot no serviría para restaurar (409 PERSISTENCE_INCOMPLETE).
        """

        with self._postgres() as pg:
            filas = pg.identidades()
        vivos = [f for f in filas if not f.borrado]
        if not vivos:
            raise PersistenceIncompleteError("rebuild sin filas vivas en PostgreSQL")
        casas = {f.casa for f in vivos if f.casa}
        try:
            for casa in casas:
                coleccion_de(casa)
        except HouseNotFoundError as exc:
            raise PersistenceIncompleteError(f"El maestro de casas está incompleto: {exc}") from exc

        snapshot_id = nuevo_id()
        self._anr1.exportar(snapshot_id, incluir_medios=True)
        resumen = self._anr1.verificar(snapshot_id)
        informe = InformePersistencia(
            modo="rebuild",
            snapshot_id=snapshot_id,
            revisados=Revisados(
                personajes_vivos=len(vivos),
                personajes_borrados=len(filas) - len(vivos),
                documentos=resumen.por_tipo.get("xml", 0),
                medios=resumen.por_tipo.get("medio", 0),
                snapshot=snapshot_id,
            ),
        )
        self._registrar(informe)
        return informe

    # --- Lectura y comparación ------------------------------------------------------

    @contextmanager
    def _postgres(self) -> Iterator[FilasPersistencia]:
        """Conexión propia por ejecución; sin `DATABASE_URL` falla con 409."""

        if self._abrir is None:
            raise PersistenceIncompleteError("Falta PostgreSQL (DATABASE_URL)")
        with self._abrir() as pg:
            yield pg

    def _leer(self, pg: FilasPersistencia) -> _Estado:
        """Lee filas, documentos y medios en una sola pasada por los tres almacenes."""

        documentos: dict[str, list[tuple[str, DocumentoPersonaje | None]]] = {}
        if self._basex is not None:
            for ruta, xml in self._basex.documentos():
                slug = ruta.rsplit("/", 1)[-1].removesuffix(".xml")
                try:
                    doc: DocumentoPersonaje | None = desde_xml(xml)
                except (XmlValidationFailedError, ValueError):
                    doc = None
                documentos.setdefault(slug, []).append((ruta, doc))
        return _Estado(
            filas={f.slug: f for f in pg.identidades()},
            documentos=documentos,
            medios=pg.todos_medios(),
        )

    def _comparar(self, estado: _Estado) -> tuple[Revisados, list[Incidencia]]:
        """Compara filas, documentos, ficheros y snapshot y devuelve recuento e incidencias."""

        incidencias: list[Incidencia] = []
        vivos = {s: f for s, f in estado.filas.items() if not f.borrado}
        revisados = Revisados(
            personajes_vivos=len(vivos),
            personajes_borrados=len(estado.filas) - len(vivos),
            documentos=sum(len(v) for v in estado.documentos.values()),
            medios=len(estado.medios),
        )
        if self._basex is not None:
            incidencias += self._comparar_documentos(vivos, estado)
        referenciados, medios = self._comparar_medios(estado.medios)
        incidencias += medios
        incidencias += self._comparar_referencias(vivos, estado.medios)
        ficheros, huerfanos = self._ficheros_huerfanos(referenciados)
        revisados.ficheros = ficheros
        incidencias += huerfanos
        revisados.snapshot, snapshot = self._comparar_snapshot(estado.medios)
        incidencias += snapshot
        return revisados, incidencias

    def _comparar_documentos(
        self, vivos: dict[str, IdentidadFila], estado: _Estado
    ) -> list[Incidencia]:
        """Documento ausente, duplicado, ilegible, en la colección equivocada o con otro id."""

        incidencias: list[Incidencia] = []
        for slug, fila in vivos.items():
            copias = estado.documentos.get(slug, [])
            if not copias:
                incidencias.append(
                    Incidencia(
                        tipo="documento_ausente", slug=slug, detalle="Fila viva sin documento"
                    )
                )
                continue
            if len(copias) > 1:
                rutas = ", ".join(r for r, _ in copias)
                incidencias.append(Incidencia(tipo="documento_duplicado", slug=slug, detalle=rutas))
            ruta, doc = copias[0]
            try:
                esperada = coleccion_de(fila.casa)
            except HouseNotFoundError:
                esperada = "?"
            if ruta.split("/", 1)[0] != esperada:
                incidencias.append(
                    Incidencia(
                        tipo="coleccion_incorrecta",
                        slug=slug,
                        detalle=f"Está en {ruta}; su casa en PostgreSQL es {fila.casa!r}",
                    )
                )
            if doc is None:
                incidencias.append(Incidencia(tipo="documento_ilegible", slug=slug, detalle=ruta))
                continue
            if (doc.potterdb_id or None) != (fila.potterdb_id or None):
                incidencias.append(
                    Incidencia(
                        tipo="potterdb_distinto",
                        slug=slug,
                        detalle=f"PostgreSQL {fila.potterdb_id!r}, BaseX {doc.potterdb_id!r}",
                    )
                )
            # Los campos documentales solo se marcan en control: si PostgreSQL también los
            # marca, hay dos marcas para un dato que solo vive en BaseX (§4.2.2).
            dobles = sorted({c for c in fila.campos_editados if c in CAMPOS_FUENTE_XML})
            if dobles:
                incidencias.append(
                    Incidencia(
                        tipo="marca_en_dos_almacenes",
                        slug=slug,
                        detalle=f"Marcado en PostgreSQL y en BaseX: {', '.join(dobles)}",
                    )
                )
            esperado = vivo_de(doc.muerte)
            if (esperado is False and fila.vivo is not False) or (
                esperado is None and fila.vivo is False
            ):
                incidencias.append(
                    Incidencia(
                        tipo="vivo_desfasado",
                        slug=slug,
                        detalle=f"vivo={fila.vivo!r} y la muerte del documento es {doc.muerte!r}",
                    )
                )
        for slug, copias in estado.documentos.items():
            if slug in vivos:
                continue
            fila_borrada = estado.filas.get(slug)
            motivo = "su personaje está borrado" if fila_borrada else "no hay fila en PostgreSQL"
            for ruta, _ in copias:
                incidencias.append(
                    Incidencia(tipo="documento_huerfano", slug=slug, detalle=f"{ruta}: {motivo}")
                )
        return incidencias

    def _ruta_medio(self, ruta: str) -> Path | None:
        """Fichero de un medio confinado a data/media; None si se sale."""

        relativa = Path(ruta)
        base = self._data if relativa.parts[:1] == ("media",) else self._media
        destino = (base / relativa).resolve()
        raiz = self._media.resolve()
        return destino if destino.is_relative_to(raiz) and destino != raiz else None

    def _comparar_medios(self, medios: list[dict[str, Any]]) -> tuple[set[Path], list[Incidencia]]:
        """Comprueba fichero, huella y ubicación de cada medio."""

        incidencias: list[Incidencia] = []
        referenciados: set[Path] = set()
        for medio in medios:
            slug, tipo, ruta = medio["slug"], medio["tipo"], medio.get("ruta")
            nombre = f"{tipo} de {slug}"
            # El póster del vídeo también es un fichero propio: si no se cuenta aquí,
            # verify lo denuncia como huérfano aunque su fila lo referencie.
            poster = medio.get("poster")
            if poster:
                fichero_poster = self._ruta_medio(str(poster))
                if fichero_poster is not None:
                    referenciados.add(fichero_poster)
            if not ruta:
                incidencias.append(
                    Incidencia(tipo="medio_sin_fichero", slug=slug, detalle=f"{nombre}: sin ruta")
                )
                continue
            fichero = self._ruta_medio(str(ruta))
            if fichero is None:
                incidencias.append(
                    Incidencia(tipo="medio_fuera_de_media", slug=slug, detalle=f"{nombre}: {ruta}")
                )
                continue
            referenciados.add(fichero)
            if not fichero.is_file():
                incidencias.append(
                    Incidencia(tipo="medio_sin_fichero", slug=slug, detalle=f"{nombre}: {ruta}")
                )
                continue
            sha = medio.get("sha256")
            if not sha or medio.get("bytes") is None:
                incidencias.append(
                    Incidencia(tipo="medio_sin_huella", slug=slug, detalle=f"{nombre}: {ruta}")
                )
            elif _sha256(fichero) != sha:
                incidencias.append(
                    Incidencia(
                        tipo="medio_checksum_distinto",
                        slug=slug,
                        detalle=f"{nombre}: el sha256 de {ruta} no coincide con su fila",
                    )
                )
        return referenciados, incidencias

    def _comparar_referencias(
        self, vivos: dict[str, IdentidadFila], medios: list[dict[str, Any]]
    ) -> list[Incidencia]:
        """La ficha y la tabla `medio` deben apuntar al mismo fichero.

        Un `retrato_ref` sin fila (o con otra ruta) dejaría un medio servible por bytes
        pero invisible para verify; se informa con `referencia_sin_medio`.
        """

        filas = {(str(m["slug"]), str(m["tipo"]), m.get("ruta")) for m in medios}
        incidencias: list[Incidencia] = []
        for slug, fila in vivos.items():
            for tipo, referencia in (
                ("retrato", fila.retrato_ref),
                ("video", fila.video_ref),
            ):
                if referencia and (slug, tipo, referencia) not in filas:
                    incidencias.append(
                        Incidencia(
                            tipo="referencia_sin_medio",
                            slug=slug,
                            detalle=f"{tipo}_ref={referencia} no tiene fila en medio",
                        )
                    )
        return incidencias

    def _ficheros_huerfanos(self, referenciados: set[Path]) -> tuple[int, list[Incidencia]]:
        """Ficheros de `data/media` que ninguna fila de `medio` referencia."""

        if not self._media.is_dir():
            return 0, []
        ficheros = 0
        incidencias: list[Incidencia] = []
        for ruta in sorted(self._media.rglob("*")):
            relativa = ruta.relative_to(self._media)
            if ruta.is_symlink() or not ruta.is_file():
                continue
            if any(parte.startswith(".") for parte in relativa.parts):
                continue  # temporales de una subida a medias
            ficheros += 1
            if ruta.resolve() not in referenciados:
                incidencias.append(
                    Incidencia(
                        tipo="medio_huerfano",
                        detalle=f"media/{relativa.as_posix()} no tiene fila en medio",
                    )
                )
        return ficheros, incidencias

    def _comparar_snapshot(
        self, medios: list[dict[str, Any]]
    ) -> tuple[str | None, list[Incidencia]]:
        """Comprueba el último snapshot: integridad de cada entrada y medios sin registro."""

        ultimo = self._anr1.ultimo()
        if ultimo is None:
            return None, []
        snapshot_id = ultimo.stem
        try:
            with LectorAnr1(ultimo) as lector:
                erroneas = lector.verificar()
                entradas = list(lector.entradas)
        except BinaryCorruptedError as exc:
            return snapshot_id, [
                Incidencia(tipo="snapshot_corrupto", detalle=f"{snapshot_id}: {exc.message}")
            ]
        if erroneas:
            return snapshot_id, [
                Incidencia(
                    tipo="snapshot_corrupto",
                    detalle=f"{snapshot_id}: entradas dañadas {', '.join(erroneas[:5])}",
                )
            ]
        conocidos: set[str] = set()
        for medio in medios:
            # El snapshot guarda también el póster del vídeo, así que su fila cuenta igual.
            for clave in ("ruta", "poster"):
                valor = medio.get(clave)
                fichero = self._ruta_medio(str(valor)) if valor else None
                if fichero is not None:
                    conocidos.add(fichero.relative_to(self._media.resolve()).as_posix())
        incidencias = [
            Incidencia(
                tipo="snapshot_medio_sin_registro",
                detalle=f"{snapshot_id}: {e.ruta} no tiene fila en medio (rebuild lo regenera)",
            )
            for e in entradas
            if e.tipo is TipoEntrada.MEDIO and e.ruta.removeprefix("media/") not in conocidos
        ]
        return snapshot_id, incidencias

    # --- Reparación -----------------------------------------------------------------

    def _corregir(
        self, incidencia: Incidencia, estado: _Estado, pg: FilasPersistencia
    ) -> Incidencia | None:
        """Solo lo que no adopta contenido: crear lo ausente, rellenar huellas, proyectar."""

        assert self._basex is not None
        slug = incidencia.slug
        if incidencia.tipo == "documento_ausente" and slug is not None:
            fila = estado.filas[slug]
            documento = DocumentoPersonaje(
                slug=slug,
                potterdb_id=fila.potterdb_id,
                actualizado_en=datetime.now(UTC),
                nombre=fila.nombre,
                alias=list(dict.fromkeys(a for a in fila.alias if a.strip())),
            )
            try:
                self._basex.guardar(ruta_documento(coleccion_de(fila.casa), slug), a_xml(documento))
            except (XmlValidationFailedError, HouseNotFoundError) as exc:
                logger.warning("reconcile_no_creado", extra={"slug": slug, "motivo": exc.message})
                return None
            return incidencia.model_copy(update={"detalle": "Documento mínimo creado"})
        if incidencia.tipo == "vivo_desfasado" and slug is not None:
            _, doc = estado.documentos[slug][0]
            assert doc is not None
            pg.actualizar_vivo(slug, vivo_de(doc.muerte))
            return incidencia.model_copy(
                update={"detalle": f"vivo recalculado: {vivo_de(doc.muerte)!r}"}
            )
        if incidencia.tipo == "medio_sin_huella" and slug is not None:
            for medio in estado.medios:
                if medio["slug"] != slug or (
                    medio.get("sha256") and medio.get("bytes") is not None
                ):
                    continue
                fichero = self._ruta_medio(str(medio.get("ruta") or ""))
                if fichero is None or not fichero.is_file():
                    continue
                pg.completar_medio(
                    slug, str(medio["tipo"]), sha256=_sha256(fichero), bytes_=fichero.stat().st_size
                )
            return incidencia.model_copy(update={"detalle": "sha256 y bytes rellenados"})
        return None

    # --- Registro de ejecuciones ----------------------------------------------------

    def _registrar(self, informe: InformePersistencia) -> None:
        """Deja en el log un resumen de la ejecución, sin volcar las incidencias enteras."""

        logger.info(
            "persistencia_terminada",
            extra={
                "modo": informe.modo,
                "incidencias": informe.por_tipo,
                "corregidas": len(informe.corregidas),
                "snapshot_id": informe.snapshot_id,
            },
        )

    def ruta_estado(self, run_id: str) -> Path:
        """Ruta del JSON de estado; el `run_id` se valida con patrón cerrado, nunca texto libre."""

        if not PATRON_ID.fullmatch(run_id):
            raise PersistenceRunNotFoundError(f"run_id no válido: {run_id!r}")
        return self._runs / f"{run_id}.json"

    def guardar_estado(self, estado: EstadoRun) -> None:
        """Escribe el estado de forma atómica: temporal y `os.replace`."""

        ruta = self.ruta_estado(estado.run_id)
        ruta.parent.mkdir(parents=True, exist_ok=True)
        temporal = ruta.with_name(f".{ruta.name}.tmp")
        temporal.write_text(estado.model_dump_json(indent=2), encoding="utf-8")
        os.replace(temporal, ruta)

    def abandonar_colgadas(self) -> int:
        """Marca en error las ejecuciones que un reinicio dejó en `en_curso`.

        El estado vive en data/persistence/<run_id>.json y nadie lo cierra si el proceso
        muere a mitad: sin esta limpieza, GET /persistence/run/{id} devolvería `en_curso`
        para siempre y rebuild seguiría contando como pendiente.
        """

        if not self._runs.is_dir():
            return 0
        colgadas = 0
        limite = datetime.now(UTC) - timedelta(hours=2)
        for ruta in sorted(self._runs.glob("*.json")):
            try:
                estado = EstadoRun.model_validate_json(ruta.read_text(encoding="utf-8"))
            except (OSError, ValueError):
                logger.warning("run_ilegible", extra={"ruta": str(ruta)})
                continue
            if estado.estado != "en_curso":
                continue
            if estado.iniciado_en > limite:
                # Otro worker puede estar ejecutándola ahora mismo.
                continue
            self.guardar_estado(
                estado.model_copy(
                    update={
                        "estado": "error",
                        "error": "INTERRUPTED",
                        "terminado_en": datetime.now(UTC),
                    }
                )
            )
            colgadas += 1
        if colgadas:
            logger.warning("persistencia_colgadas", extra={"cerradas": colgadas})
        return colgadas

    def estado(self, run_id: str) -> EstadoRun:
        """Lee el estado guardado o falla con 404 si ese run_id no existe."""

        ruta = self.ruta_estado(run_id)
        if not ruta.is_file():
            raise PersistenceRunNotFoundError(f"No hay ninguna ejecución con run_id {run_id}")
        return EstadoRun.model_validate_json(ruta.read_text(encoding="utf-8"))

    def lanzar(self, estado: EstadoRun) -> EstadoRun:
        """Ejecuta el run y deja su estado final, haya ido bien o mal (auditoría)."""

        try:
            informe = self.ejecutar(estado.modo)
            estado = estado.model_copy(update={"estado": "ok", "informe": informe})
        except AnuarioError as exc:
            estado = estado.model_copy(update={"estado": "error", "error": exc.code.value})
            logger.warning(
                "persistencia_fallo",
                extra={"run_id": estado.run_id, "modo": estado.modo, "code": exc.code},
            )
        except Exception:
            estado = estado.model_copy(update={"estado": "error", "error": "INTERNAL_ERROR"})
            logger.exception("persistencia_fallo", extra={"run_id": estado.run_id})
        estado.terminado_en = datetime.now(UTC)
        self.guardar_estado(estado)
        return estado


class _FilasPsycopg:
    """FilasPersistencia sobre una conexión real: el repositorio de PostgreSQL y su commit."""

    def __init__(self, conexion: Any) -> None:
        """Envuelve la conexión real; psycopg se importa aquí para no cargarlo sin base."""

        from app.repositories.postgres import RepositorioPostgres

        self._conexion = conexion
        self._repo = RepositorioPostgres(conexion)

    def identidades(self) -> list[IdentidadFila]:
        """Delegación directa en el repositorio de PostgreSQL."""

        return self._repo.identidades()

    def todos_medios(self) -> list[dict[str, Any]]:
        """Delegación directa en el repositorio de PostgreSQL."""

        return self._repo.todos_medios()

    def actualizar_vivo(self, slug: str, vivo: bool | None) -> bool:
        """Recalcula `vivo` con la misma regla que la capa XML."""

        return self._repo.actualizar_vivo(slug, vivo)

    def completar_medio(self, slug: str, tipo: str, *, sha256: str, bytes_: int) -> bool:
        """Rellena huella y tamaño de un medio ya existente."""

        return self._repo.completar_medio(slug, tipo, sha256=sha256, bytes_=bytes_)

    def commit(self) -> None:
        """Confirma en la conexión real lo que reconcile ha corregido."""

        self._conexion.commit()


def abrir_postgres(dsn: str) -> AbrirPostgres:
    """Una conexión propia por ejecución: el run corre en segundo plano."""

    @contextmanager
    def abrir() -> Iterator[FilasPersistencia]:
        """Abre y cierra la conexión de una ejecución; revierte lo no confirmado."""

        from app.repositories.conexion import conectar

        conexion = conectar(dsn)
        try:
            yield _FilasPsycopg(conexion)
        finally:
            conexion.rollback()
            conexion.close()

    return abrir


def crear_servicio_persistencia(
    settings: Settings, basex: RepositorioBaseX | None, anr1: ServicioAnr1
) -> ServicioPersistencia:
    """Arma el servicio con la configuración real de la API (rutas de datos y capas)."""

    return ServicioPersistencia(
        basex=basex,
        abrir_postgres=abrir_postgres(settings.database_url) if settings.database_url else None,
        anr1=anr1,
        data_dir=settings.data_dir,
        media_dir=settings.media_dir,
        runs_dir=settings.persistence_dir,
    )
