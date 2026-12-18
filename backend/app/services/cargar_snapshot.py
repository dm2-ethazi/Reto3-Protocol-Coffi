"""Verifica y carga copias ANR1 completas en una instalación vacía."""

import hashlib
import logging
import re
from collections.abc import Iterator
from contextlib import ExitStack
from pathlib import Path
from typing import Any

import psycopg
from psycopg import sql

from app.core.config import Settings
from app.core.errors import BinaryCorruptedError, ValidationFailedError
from app.models.snapshot import ResumenSnapshot
from app.repositories.anr1 import EntradaIndice, LectorAnr1, TipoEntrada
from app.repositories.basex import RepositorioBaseX, crear_repositorio_basex
from app.repositories.xml_documento import desde_xml, ruta_documento
from app.services.snapshots import TABLAS, resumen_snapshot

logger = logging.getLogger(__name__)
_CSV = sql.SQL(r" (FORMAT csv, HEADER {}, NULL '\N', ENCODING 'UTF8')")
_MEDIA = re.compile(r"[a-z0-9]+(?:-[a-z0-9]+)*/(?:retrato\.jpg|video\.mp4|video-poster\.jpg)")
_BORRAR_XML = "declare variable $ruta external; db:delete('anuario', $ruta)"


def _tablas(lector: LectorAnr1) -> Iterator[tuple[str, EntradaIndice]]:
    """Comprueba el conjunto y el orden de las tablas antes de interpolar identificadores."""
    entradas = {e.ruta: e for e in lector.entradas if e.tipo is TipoEntrada.CSV}
    esperadas = [f"csv/{tabla}.csv" for tabla in TABLAS]
    if lector.manifiesto().get("tablas") != esperadas or entradas.keys() != set(esperadas):
        raise BinaryCorruptedError("El manifiesto no contiene las tablas en el orden de carga")
    for tabla, ruta in zip(TABLAS, esperadas, strict=True):
        yield tabla, entradas[ruta]


def _ruta_medio(entrada: EntradaIndice) -> str:
    """Restringe los ficheros a las rutas propias del almacén de medios."""
    ruta = entrada.ruta.removeprefix("media/")
    if ruta == entrada.ruta or not _MEDIA.fullmatch(ruta):
        raise BinaryCorruptedError(f"Ruta de medio inválida: {entrada.ruta}")
    return ruta


def _leer_xml(lector: LectorAnr1, entrada: EntradaIndice) -> tuple[str, str]:
    """Contrasta la identidad y la colección con la ruta antes de enviar el XML."""
    texto = lector.leer(entrada).decode("utf-8")
    if "<!DOCTYPE" in texto:
        raise BinaryCorruptedError("El XML contiene una declaración DOCTYPE")
    documento = desde_xml(texto)
    coleccion = entrada.ruta.removeprefix("xml/").split("/", 1)[0]
    ruta = ruta_documento(coleccion, documento.slug)
    if entrada.ruta != f"xml/{ruta}":
        raise BinaryCorruptedError(f"Ruta XML inconsistente: {entrada.ruta}")
    return ruta, texto


def _cargar_tabla(
    cursor: psycopg.Cursor[Any], lector: LectorAnr1, tabla: str, entrada: EntradaIndice
) -> None:
    """Carga la tabla y contrasta cada fila con una copia temporal del mismo CSV.

    La comparación se hace en la base porque ni el orden físico de las filas ni la zona
    horaria del servidor tienen por qué coincidir con los del equipo de origen.
    """
    destino = sql.Identifier("public", tabla)
    temporal = sql.Identifier("pg_temp", f"copia_{tabla}")
    cursor.execute(
        sql.SQL("CREATE TEMP TABLE {} (LIKE {}) ON COMMIT DROP").format(
            sql.Identifier(f"copia_{tabla}"), destino
        )
    )
    for tabla_sql in (destino, temporal):
        with cursor.copy(
            sql.SQL("COPY {} FROM STDIN WITH").format(tabla_sql) + _CSV.format(sql.SQL("MATCH"))
        ) as copia:
            for bloque in lector.flujo(entrada):
                copia.write(bloque)
    cursor.execute(
        sql.SQL(
            "SELECT EXISTS ((TABLE {0} EXCEPT ALL TABLE {1})"
            " UNION ALL (TABLE {1} EXCEPT ALL TABLE {0}))"
        ).format(destino, temporal)
    )
    fila = cursor.fetchone()
    if fila is None or fila[0]:
        raise BinaryCorruptedError(f"Las filas cargadas en {tabla} difieren de las originales")


def _secuencias(cursor: psycopg.Cursor[Any]) -> None:
    """Reinicia las secuencias de los IDs explícitos con ALTER SEQUENCE transaccional."""
    for tabla in ("personaje", "medio"):
        cursor.execute(
            sql.SQL("SELECT COALESCE(max(id), 0) + 1 FROM {}").format(
                sql.Identifier("public", tabla)
            )
        )
        fila = cursor.fetchone()
        assert fila is not None
        cursor.execute(
            sql.SQL("ALTER SEQUENCE {} RESTART WITH {}").format(
                sql.Identifier("public", f"{tabla}_id_seq"), sql.Literal(fila[0])
            )
        )


def _limpiar_xml(basex: RepositorioBaseX, ruta: str) -> None:
    """Borra exclusivamente el documento que intentó crear la carga."""
    try:
        basex.consultar(_BORRAR_XML, {"ruta": ruta})
    except Exception:
        logger.exception("No se pudo limpiar el XML de la carga: %s", ruta)


def _colocar_medio(
    lector: LectorAnr1, entrada: EntradaIndice, raiz: Path, limpieza: ExitStack
) -> None:
    """Escribe en modo exclusivo, comprueba los bytes y registra la limpieza."""
    destino = raiz / _ruta_medio(entrada)
    if destino.parent.is_symlink() or not destino.resolve().is_relative_to(raiz.resolve()):
        raise BinaryCorruptedError("El destino del medio sale de la carpeta de medios")
    if not destino.parent.exists():
        destino.parent.mkdir()
        limpieza.callback(destino.parent.rmdir)
    huella = hashlib.sha256()
    with destino.open("xb") as fichero:
        limpieza.callback(destino.unlink, missing_ok=True)
        for bloque in lector.flujo(entrada):
            fichero.write(bloque)
            huella.update(bloque)
    if huella.hexdigest() != entrada.sha256:
        raise BinaryCorruptedError(f"El medio {entrada.ruta} no coincide con su sha256")


def _aplicar(settings: Settings, lector: LectorAnr1) -> None:
    """Mantiene el bloqueo SQL hasta confirmar la carga o compensar un fallo."""
    if not settings.database_url:
        raise ValidationFailedError("La carga requiere PostgreSQL")
    basex = crear_repositorio_basex(settings)
    if basex is None:
        raise ValidationFailedError("La carga requiere BaseX")
    raiz = settings.media_dir
    with ExitStack() as limpieza:
        with psycopg.connect(settings.database_url) as conexion, conexion.cursor() as cursor:
            cursor.execute(
                "LOCK TABLE public.casa, public.importacion, public.personaje, "
                "public.medio IN ACCESS EXCLUSIVE MODE"
            )
            cursor.execute(
                "SELECT EXISTS (SELECT FROM public.personaje) OR EXISTS (SELECT FROM public.medio)"
            )
            fila = cursor.fetchone()
            if (
                fila is None
                or fila[0]
                or basex.documentos()
                or raiz.is_symlink()
                or (raiz.exists() and any(raiz.iterdir()))
            ):
                raise ValidationFailedError("La carga requiere un anuario vacío")
            cursor.execute("DELETE FROM public.casa")
            cursor.execute("DELETE FROM public.importacion")
            for tabla, entrada in _tablas(lector):
                _cargar_tabla(cursor, lector, tabla, entrada)
            _secuencias(cursor)
            for entrada in lector.entradas:
                if entrada.tipo is TipoEntrada.XML:
                    ruta, documento = _leer_xml(lector, entrada)
                    limpieza.callback(_limpiar_xml, basex, ruta)
                    basex.guardar(ruta, documento)
                elif entrada.tipo is TipoEntrada.MEDIO:
                    if not raiz.exists():
                        raiz.mkdir(parents=True)
                        limpieza.callback(raiz.rmdir)
                    _colocar_medio(lector, entrada, raiz, limpieza)
        limpieza.pop_all()


def cargar_snapshot(settings: Settings, ruta: Path, *, aplicar: bool = False) -> ResumenSnapshot:
    """Verifica el fichero íntegro y, si se solicita, carga las tres capas."""
    with LectorAnr1(ruta) as lector:
        erroneas = lector.verificar()
        if erroneas:
            raise BinaryCorruptedError(f"Entradas dañadas: {', '.join(erroneas[:5])}")
        tuple(_tablas(lector))
        for entrada in lector.entradas:
            if entrada.tipo is TipoEntrada.XML:
                _leer_xml(lector, entrada)
            elif entrada.tipo is TipoEntrada.MEDIO:
                if not lector.cabecera.incluye_medios:
                    raise BinaryCorruptedError("El snapshot declara que no contiene medios")
                _ruta_medio(entrada)
        manifiesto = lector.manifiesto()
        snapshot_id = manifiesto.get("snapshot_id")
        if not isinstance(snapshot_id, str):
            raise BinaryCorruptedError("El manifiesto carece de identificador")
        resumen = resumen_snapshot(snapshot_id, lector)
        if aplicar:
            _aplicar(settings, lector)
        return resumen
