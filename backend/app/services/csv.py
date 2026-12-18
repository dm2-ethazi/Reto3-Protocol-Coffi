"""ServicioCsv: proyección CSV de 23 columnas e importación (contrato §4.3, issue #9).

El CSV no se persiste: se calcula en streaming desde PostgreSQL cuando un cliente lo
pide y se carga con POST /imports/csv. El servicio no conoce HTTP ni abre transacciones:
quien lo usa decide cuándo confirmar o revertir, igual que con el repositorio.

La importación valida el fichero entero antes de escribir, respeta `campos_editados`
(§4.2.2) y no inventa `row_hash`: acepta el del fichero para que la ida y vuelta desde
la exportación conserve la huella.
"""

import csv
import io
import json
import time
from collections.abc import Iterable, Iterator, Mapping, Sequence
from datetime import UTC, datetime
from pathlib import Path
from typing import Any, Final
from uuid import UUID, uuid4

from pydantic import BaseModel, ValidationError

from app.core.defensas import json_profundo
from app.core.errors import ValidationFailedError
from app.core.rutas import confinada
from app.models.csv import COLUMNAS_CSV, NULO, FichaCsv, InformeCsv, ModoCsv
from app.models.personaje import CampoEditado, Personaje, Ubicacion, Varita
from app.repositories.postgres import CAMPOS_FUENTE, RepositorioPostgres

_SALTO: Final[str] = "\r\n"

_TRUE: Final[frozenset[str]] = frozenset({"true", "1"})
_FALSE: Final[frozenset[str]] = frozenset({"false", "0"})


def _json_texto(valor: Any) -> str:
    """Serializa sin escapar acentos: el fichero es UTF-8."""

    return json.dumps(valor, ensure_ascii=False)


def _celda(valor: Any) -> str:
    """Valor de Python → celda del CSV con la regla de §4.3."""

    if valor is None:
        return NULO
    if isinstance(valor, bool):
        return "true" if valor else "false"
    if isinstance(valor, datetime):
        return valor.isoformat()
    if isinstance(valor, BaseModel):
        return _json_texto(valor.model_dump(mode="json", exclude_none=True))
    if isinstance(valor, list):
        return _json_texto(
            [
                elemento.model_dump(mode="json", exclude_none=True)
                if isinstance(elemento, BaseModel)
                else elemento
                for elemento in valor
            ]
        )
    texto = str(valor)
    return "'" + texto if _necesita_escape(texto) else texto


def _necesita_escape(texto: str) -> bool:
    """Escapa fórmulas, el indicador de nulo literal y el propio prefijo."""
    return (
        texto == NULO
        or texto.startswith(("'", "\t", "\r", "\n"))
        or texto.lstrip().startswith(("=", "+", "-", "@"))
    )


def _desescapar(texto: str) -> str:
    """Retira exactamente un prefijo de exportación."""
    return texto[1:] if texto.startswith("'") and _necesita_escape(texto[1:]) else texto


def _celdas(personaje: Personaje) -> list[str]:
    """Las 23 columnas en el orden del contrato."""

    return [_celda(getattr(personaje, columna)) for columna in COLUMNAS_CSV]


def _texto(valor: str) -> str | None:
    """Celda `\\N` → `None`; cualquier otro texto se respeta tal cual."""

    return None if valor == NULO else _desescapar(valor)


def _json(valor: str, campo: str) -> Any:
    """Celda JSON → objeto de Python; el error siempre nombra el campo culpable."""

    if valor == NULO:
        return None
    try:
        if json_profundo(valor.encode()):
            raise ValidationFailedError(f"«{campo}» supera la profundidad máxima")
        return json.loads(valor)
    except (ValueError, RecursionError) as exc:
        raise ValidationFailedError(f"«{campo}» no es JSON válido") from exc


def _alias(valor: str) -> list[str]:
    """`alias` es un array JSON de textos; `\\N` se lee como lista vacía."""

    datos = _json(valor, "alias")
    if datos is None:
        return []
    if not isinstance(datos, list) or not all(isinstance(item, str) for item in datos):
        raise ValidationFailedError("«alias» debe ser un array JSON de textos")
    return [str(item) for item in datos]


def _varita(valor: str) -> Varita | None:
    """`varita` es un objeto JSON con madera, núcleo y longitud."""

    datos = _json(valor, "varita")
    if datos is None:
        return None
    if not isinstance(datos, dict):
        raise ValidationFailedError("«varita» debe ser un objeto JSON")
    return Varita.model_validate(datos)


def _ubicacion(valor: str) -> Ubicacion | None:
    """`ubicacion` es un objeto JSON con latitud, longitud y nombre del lugar."""

    datos = _json(valor, "ubicacion")
    if datos is None:
        return None
    if not isinstance(datos, dict):
        raise ValidationFailedError("«ubicacion» debe ser un objeto JSON")
    return Ubicacion.model_validate(datos)


def _marcas(valor: str) -> list[CampoEditado]:
    """`campos_editados` admite objetos completos o solo el nombre del campo."""

    datos = _json(valor, "campos_editados")
    if datos is None:
        return []
    if not isinstance(datos, list):
        raise ValidationFailedError("«campos_editados» debe ser un array JSON")
    marcas: list[CampoEditado] = []
    for elemento in datos:
        if isinstance(elemento, dict):
            marcas.append(CampoEditado.model_validate(elemento))
        elif isinstance(elemento, str):
            marcas.append(CampoEditado(campo=elemento))
        else:
            raise ValidationFailedError("«campos_editados» solo admite objetos o textos")
    return marcas


def _booleano(valor: str) -> bool | None:
    """`vivo` solo acepta `true`/`false` (o 1/0); un vacío es error, no `None`."""

    if valor == NULO:
        return None
    limpio = valor.strip().lower()
    if limpio in _TRUE:
        return True
    if limpio in _FALSE:
        return False
    raise ValidationFailedError("«vivo» debe ser un booleano explícito (true o false)")


def _entero(valor: str) -> int | None:
    """`video_duracion_s` en segundos; vacío → `None`."""

    if valor == NULO:
        return None
    try:
        return int(valor)
    except ValueError as exc:
        raise ValidationFailedError("«video_duracion_s» debe ser un entero") from exc


def _fecha(valor: str) -> datetime | None:
    """ISO 8601 con zona; una fecha sin zona se interpreta como UTC."""

    if valor == NULO or not valor.strip():
        return None
    try:
        momento = datetime.fromisoformat(valor)
    except ValueError as exc:
        raise ValidationFailedError("la fecha no está en ISO 8601") from exc
    return momento if momento.tzinfo is not None else momento.replace(tzinfo=UTC)


def _uuid(valor: str) -> UUID | None:
    """`import_id` del fichero se acepta tal cual, para que la ida y vuelta lo conserve."""

    if valor == NULO or not valor.strip():
        return None
    try:
        return UUID(valor)
    except ValueError as exc:
        raise ValidationFailedError("«import_id» no es un UUID") from exc


def _indices(cabecera: Sequence[str]) -> dict[str, int]:
    """Posición de cada columna; las que sobran se ignoran y las que faltan son error."""

    posiciones = {nombre: posicion for posicion, nombre in enumerate(cabecera)}
    faltan = [columna for columna in COLUMNAS_CSV if columna not in posiciones]
    if faltan:
        raise ValidationFailedError(f"Faltan columnas en el CSV: {', '.join(faltan)}")
    return {columna: posiciones[columna] for columna in COLUMNAS_CSV}


def _mensaje(error: ValidationError) -> str:
    """Primer error de pydantic, resumido como «campo no es válido»."""

    primero = error.errors()[0]
    campo = ".".join(str(parte) for parte in primero["loc"]) or "fila"
    return f"«{campo}» no es válido"


def _fila(celdas: Sequence[str], indices: Mapping[str, int], ancho: int) -> FichaCsv:
    """Una fila del fichero → ficha validada, sin tocar la base de datos."""

    if len(celdas) != ancho:
        raise ValidationFailedError(f"se esperaban {ancho} columnas y hay {len(celdas)}")
    valor = {columna: celdas[posicion] for columna, posicion in indices.items()}
    try:
        return FichaCsv(
            slug=valor["slug"],
            nombre=_desescapar(valor["nombre"]),
            row_hash=_desescapar(valor["row_hash"]),
            potterdb_id=_texto(valor["potterdb_id"]),
            nombre_original=_texto(valor["nombre_original"]),
            especie=_texto(valor["especie"]),
            genero=_texto(valor["genero"]),
            casa=_texto(valor["casa"]),
            rol=_texto(valor["rol"]),
            descripcion=_texto(valor["descripcion"]),
            patronus=_texto(valor["patronus"]),
            vivo=_booleano(valor["vivo"]),
            alias=_alias(valor["alias"]),
            varita=_varita(valor["varita"]),
            ubicacion=_ubicacion(valor["ubicacion"]),
            retrato_ref=_texto(valor["retrato_ref"]),
            video_ref=_texto(valor["video_ref"]),
            video_duracion_s=_entero(valor["video_duracion_s"]),
            import_id=_uuid(valor["import_id"]),
            actualizado_en=_fecha(valor["actualizado_en"]),
            borrado_en=_fecha(valor["borrado_en"]),
            campos_editados=_marcas(valor["campos_editados"]),
        )
    except ValidationError as exc:
        raise ValidationFailedError(_mensaje(exc)) from exc


def _con_ficheros(fila: FichaCsv, media_dir: Path | None) -> FichaCsv:
    """Retira las referencias de medios que no tienen fichero real en data/media.

    Una fila del CSV no puede dejar un `retrato_ref` suelto: verify cuenta como huérfano
    el fichero sin fila, y una referencia sin fichero dejaría la ficha apuntando a algo
    que no existe. Si el fichero no está, el campo queda NULL.
    """

    if media_dir is None:
        return fila
    cambios: dict[str, str | None] = {}
    for campo in ("retrato_ref", "video_ref"):
        referencia = getattr(fila, campo)
        if referencia is None:
            continue
        ruta = confinada(media_dir, referencia, con_prefijo=True)
        if ruta is None or not ruta.is_file():
            cambios[campo] = None
    return fila.model_copy(update=cambios) if cambios else fila


def _respetar_marcas(existente: Personaje | None, fila: FichaCsv) -> tuple[FichaCsv, int]:
    """Conserva los campos de fuente marcados en la fila que ya estaba (§4.2.2).

    Devuelve la ficha que se escribiría y cuántos campos se han conservado. La marca
    local se mantiene aunque el fichero no la traiga: sigue siendo una edición.
    """

    if existente is None:
        return fila, 0
    editados = {marca.campo for marca in existente.campos_editados}
    conservados = [campo for campo in CAMPOS_FUENTE if campo in editados]
    if not conservados:
        return fila, 0

    valores: dict[str, Any] = {campo: getattr(existente, campo) for campo in conservados}
    marcas = list(fila.campos_editados)
    presentes = {marca.campo for marca in marcas}
    marcas.extend(marca for marca in existente.campos_editados if marca.campo not in presentes)
    valores["campos_editados"] = marcas
    return fila.model_copy(update=valores), len(conservados)


class ServicioCsv:
    """Exporta e importa el CSV de personajes; no conoce HTTP ni confirma transacciones."""

    def __init__(
        self,
        repositorio: RepositorioPostgres,
        media_dir: Path | None = None,
    ) -> None:
        """Recibe el repositorio; la transacción la decide quien llama, no el servicio."""

        self._repo = repositorio
        self._media = media_dir

    # -- exportación --------------------------------------------------------

    def exportar(self) -> Iterator[str]:
        """CSV de 23 columnas en streaming, sin fichero ni caché en disco (§4.3)."""

        return self.proyectar(self._repo.personajes())

    def proyectar(self, personajes: Iterable[Personaje]) -> Iterator[str]:
        """Cabecera y una línea por personaje."""

        buffer = io.StringIO()
        escritor = csv.writer(buffer, lineterminator=_SALTO)
        escritor.writerow(COLUMNAS_CSV)
        yield buffer.getvalue()
        for personaje in personajes:
            buffer.seek(0)
            buffer.truncate(0)
            escritor.writerow(_celdas(personaje))
            yield buffer.getvalue()

    # -- importación --------------------------------------------------------

    def leer(self, datos: bytes) -> list[FichaCsv]:
        """Parsea y valida el fichero entero: una sola fila mala no escribe nada."""

        try:
            texto = datos.decode("utf-8-sig")
        except UnicodeDecodeError as exc:
            raise ValidationFailedError("El CSV no está en UTF-8") from exc

        lector = csv.reader(io.StringIO(texto, newline=""))
        try:
            cabecera = next(lector, None)
        except csv.Error as exc:
            raise ValidationFailedError("Cabecera CSV inválida") from exc
        if cabecera is None:
            raise ValidationFailedError("El CSV está vacío")
        indices = _indices([nombre.strip().lstrip("\ufeff") for nombre in cabecera])
        ancho = len(cabecera)

        fichas: list[FichaCsv] = []
        errores: list[str] = []
        try:
            for numero, celdas in enumerate(lector, start=2):
                if not any(celda.strip() for celda in celdas):
                    continue
                try:
                    fichas.append(_fila(celdas, indices, ancho))
                except ValidationFailedError as exc:
                    errores.append(f"fila {numero}: {exc}")
        except csv.Error as exc:
            raise ValidationFailedError("El CSV no se puede leer como RFC 4180") from exc

        if errores:
            raise ValidationFailedError("; ".join(errores[:5]))
        return fichas

    def importar(self, filas: Sequence[FichaCsv], *, modo: ModoCsv) -> InformeCsv:
        """Carga las filas: empty vacía antes, merge respeta marcas y dry-run no confirma.

        El servicio escribe siempre; en `dry-run` la ruta revierte la transacción al
        terminar, de modo que el informe dice qué habría pasado sin dejar rastro.
        """

        inicio = time.perf_counter()
        import_id = uuid4()
        if modo == "empty":
            self._repo.vaciar_personajes()
        self._repo.iniciar_importacion(import_id)

        altas = actualizaciones = sin_cambios = conservados = 0
        for fila in filas:
            existente = self._repo.buscar_para_csv(fila.slug, fila.potterdb_id)
            escrita, preservados = _respetar_marcas(existente, fila)
            escrita = _con_ficheros(escrita, self._media)
            if existente is not None and existente.row_hash == escrita.row_hash:
                sin_cambios += 1
                continue
            self._repo.guardar_csv(escrita, import_id=import_id)
            conservados += preservados
            if existente is None:
                altas += 1
            else:
                actualizaciones += 1

        duracion_ms = int((time.perf_counter() - inicio) * 1000)
        self._repo.cerrar_importacion(
            import_id,
            altas=altas,
            actualizaciones=actualizaciones,
            conservados_por_edicion=conservados,
            duracion_ms=duracion_ms,
            estado="ok",
        )
        return InformeCsv(
            import_id=import_id,
            modo=modo,
            filas=len(filas),
            altas=altas,
            actualizaciones=actualizaciones,
            sin_cambios=sin_cambios,
            conservados_por_edicion=conservados,
            duracion_ms=duracion_ms,
        )
