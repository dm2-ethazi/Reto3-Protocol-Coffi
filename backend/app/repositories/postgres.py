"""Repositorio de PostgreSQL con SQL explícito (issue #6).

Cubre el contrato §4.2 (emparejamiento por `potterdb_id` e importación idempotente),
§4.2.2 (marca por campo en `campos_editados`) y §5.2 (consultas objeto-relacionales
Q1–Q5). No hay ORM: cada sentencia está escrita a mano y parametrizada.

Transacciones: el repositorio no confirma ni revierte. Quien lo usa abre la conexión y
decide cuándo hacer `commit`, de forma que el valor editado y su marca entran en la
misma transacción, como exige §4.2.2.
"""

import hashlib
import json
from collections.abc import Iterator, Mapping, Sequence
from typing import Any, Final
from uuid import UUID

import psycopg

from app.core.errors import (
    CharacterNotFoundError,
    DBIntegrityError,
    HouseNotFoundError,
    ImportInProgressError,
    SlugAlreadyExistsError,
)
from app.core.limpieza import variantes_rol
from app.models.csv import FichaCsv
from app.models.importacion import ConservadosPorAlmacen, InformeImportacion
from app.models.persistencia import IdentidadFila
from app.models.personaje import (
    CampoEditado,
    Casa,
    FichaFuente,
    LugarPersonaje,
    Personaje,
    PersonajeNuevo,
    PersonajePatch,
    ResultadoUpsert,
    Ubicacion,
    Varita,
)
from app.repositories.conexion import Conexion, Parametros

# Campos que la fuente puede refrescar y que, por tanto, se protegen con la marca (§4.2.2).
CAMPOS_FUENTE: Final[tuple[str, ...]] = (
    "nombre",
    "nombre_original",
    "especie",
    "genero",
    "casa",
    "patronus",
    "varita",
    "varitas",
    "alias",
)

_COLUMNAS: Final[str] = (
    "p.id, p.slug, p.potterdb_id, p.nombre, p.nombre_original, p.especie, p.genero,"
    " p.casa, p.rol, p.descripcion, p.patronus, p.vivo, p.alias,"
    " (p.varita).madera AS varita_madera,"
    " (p.varita).nucleo AS varita_nucleo,"
    " (p.varita).longitud_cm AS varita_longitud_cm,"
    " p.varitas,"
    " (p.ubicacion).latitud AS latitud,"
    " (p.ubicacion).longitud AS longitud,"
    " (p.ubicacion).nombre_lugar AS nombre_lugar,"
    " p.retrato_ref, p.video_ref, p.video_duracion_s, p.import_id,"
    " p.actualizado_en, p.row_hash, p.borrado_en, p.campos_editados"
)

_COLUMNAS_MEDIO: Final[str] = (
    "m.id, m.slug, m.tipo, m.mime, m.bytes, m.sha256, m.ancho, m.alto, m.duracion_s,"
    " m.origen, m.estado, m.ruta, m.poster, m.codec, m.bitrate, m.actualizado_en"
)

# Un solo viaje para las dos claves de §4.2.1: gana el emparejamiento por potterdb_id y,
# solo si no hay ninguno, se usa el slug (fila heredada que se adopta).
_BUSCAR = (
    "SELECT p.id, p.slug, p.potterdb_id, p.row_hash, p.borrado_en, p.campos_editados"
    " FROM personaje p"
    " WHERE p.potterdb_id = %(potterdb_id)s OR p.slug = %(slug)s"
    " ORDER BY (p.potterdb_id = %(potterdb_id)s) DESC NULLS LAST, p.id"
    " LIMIT 1"
)

#: La fuente cambió el id del recurso: la fila emparejada por slug conserva su sitio.
_REIDENTIFICAR = (
    "UPDATE personaje AS p SET potterdb_id = %(potterdb_id)s WHERE p.id = %(id)s RETURNING p.id"
)

_ADOPTAR = (
    "UPDATE personaje AS p"
    " SET potterdb_id = %(potterdb_id)s"
    " WHERE p.id = %(id)s AND p.potterdb_id IS NULL"
    " RETURNING p.id"
)

_UPSERT = (
    "INSERT INTO personaje AS p ("
    " potterdb_id, slug, nombre, nombre_original, especie, genero, casa, rol,"
    " patronus, vivo, alias, varita, varitas, ubicacion, retrato_ref, video_ref,"
    " video_duracion_s, import_id, row_hash)"
    " VALUES ("
    " %(potterdb_id)s, %(slug)s, %(nombre)s, %(nombre_original)s, %(especie)s,"
    " %(genero)s, %(casa)s, %(rol)s, %(patronus)s, %(vivo)s,"
    " %(alias)s::text[],"
    " CASE WHEN %(varita_madera)s::text IS NULL"
    "           AND %(varita_nucleo)s::text IS NULL"
    "           AND %(varita_longitud)s::numeric IS NULL"
    "      THEN NULL"
    "      ELSE ROW(%(varita_madera)s::varchar, %(varita_nucleo)s::varchar,"
    "               %(varita_longitud)s::numeric)::tipo_varita"
    " END,"
    " %(varitas)s,"
    " CASE WHEN %(latitud)s::numeric IS NULL THEN NULL"
    "      ELSE ROW(%(latitud)s::numeric, %(longitud)s::numeric,"
    "               %(nombre_lugar)s::varchar)::tipo_ubicacion"
    " END,"
    " %(retrato_ref)s, %(video_ref)s, %(video_duracion_s)s, %(import_id)s, %(row_hash)s)"
    " ON CONFLICT (potterdb_id) DO UPDATE SET"
    " nombre = CASE WHEN 'nombre' = ANY(%(editados)s::text[])"
    "               THEN p.nombre ELSE EXCLUDED.nombre END,"
    " nombre_original = CASE WHEN 'nombre_original' = ANY(%(editados)s::text[])"
    "                        THEN p.nombre_original ELSE EXCLUDED.nombre_original END,"
    " especie = CASE WHEN 'especie' = ANY(%(editados)s::text[])"
    "                THEN p.especie ELSE EXCLUDED.especie END,"
    " genero = CASE WHEN 'genero' = ANY(%(editados)s::text[])"
    "               THEN p.genero ELSE EXCLUDED.genero END,"
    " casa = CASE WHEN 'casa' = ANY(%(editados)s::text[])"
    "             THEN p.casa ELSE EXCLUDED.casa END,"
    " patronus = CASE WHEN 'patronus' = ANY(%(editados)s::text[])"
    "                 THEN p.patronus ELSE EXCLUDED.patronus END,"
    " varita = CASE WHEN 'varita' = ANY(%(editados)s::text[])"
    "               THEN p.varita ELSE EXCLUDED.varita END,"
    " varitas = CASE WHEN 'varitas' = ANY(%(editados)s::text[])"
    "                THEN p.varitas ELSE EXCLUDED.varitas END,"
    " alias = CASE WHEN 'alias' = ANY(%(editados)s::text[])"
    "              THEN p.alias ELSE EXCLUDED.alias END,"
    " vivo = COALESCE(EXCLUDED.vivo, p.vivo),"
    " rol = COALESCE(EXCLUDED.rol, p.rol),"
    " retrato_ref = COALESCE(EXCLUDED.retrato_ref, p.retrato_ref),"
    " video_ref = COALESCE(EXCLUDED.video_ref, p.video_ref),"
    " video_duracion_s = COALESCE(EXCLUDED.video_duracion_s, p.video_duracion_s),"
    " actualizado_en = now(),"
    " row_hash = EXCLUDED.row_hash,"
    " import_id = EXCLUDED.import_id"
    " RETURNING " + _COLUMNAS
)

# Q1: proyecta y filtra el atributo del compuesto sin JOIN (índice de expresión).
_Q1 = (
    "SELECT p.nombre, (p.ubicacion).nombre_lugar AS lugar,"
    " round((p.ubicacion).latitud, 4) AS latitud_redondeada"
    " FROM personaje p"
    " WHERE (p.ubicacion).nombre_lugar = %s AND p.borrado_en IS NULL"
    " ORDER BY p.nombre"
)

# Q2: contención del array resuelta por el GIN de alias.
_Q2 = (
    f"SELECT {_COLUMNAS} FROM personaje p"
    " WHERE p.alias @> ARRAY[%s]::text[] AND p.borrado_en IS NULL"
    " ORDER BY p.slug"
)

# Q3: igualdad del compuesto como una sola unidad.
_Q3 = (
    f"SELECT {_COLUMNAS} FROM personaje p"
    " WHERE p.ubicacion ="
    " ROW(%s::numeric, %s::numeric, %s::varchar)::tipo_ubicacion"
    " AND p.borrado_en IS NULL"
    " ORDER BY p.slug"
)

# Q4: sustituye la ubicación completa y devuelve el lugar escrito (ruta de Android).
_Q4 = (
    "UPDATE personaje AS p"
    " SET ubicacion = ROW(%(latitud)s::numeric, %(longitud)s::numeric,"
    "                      %(nombre_lugar)s::varchar)::tipo_ubicacion,"
    "     actualizado_en = now()"
    " WHERE p.slug = %(slug)s AND p.borrado_en IS NULL"
    " RETURNING " + _COLUMNAS
)

# Q5: cambia solo nombre_lugar recomponiendo el compuesto con lo almacenado.
_Q5 = (
    "UPDATE personaje AS p"
    " SET ubicacion = ROW((p.ubicacion).latitud, (p.ubicacion).longitud,"
    "                      %(nombre_lugar)s::varchar)::tipo_ubicacion,"
    "     actualizado_en = now()"
    " WHERE p.slug = %(slug)s AND p.borrado_en IS NULL AND p.ubicacion IS NOT NULL"
    " RETURNING " + _COLUMNAS
)

_LISTAR_BASE: Final[str] = (
    f"SELECT {_COLUMNAS} FROM personaje p WHERE p.borrado_en IS NULL AND f_nombre_propio(p.nombre)"
)

_DETALLE: Final[str] = (
    f"SELECT {_COLUMNAS} FROM personaje p WHERE p.slug = %s AND p.borrado_en IS NULL"
)

_FILA_CAPA: Final[str] = f"SELECT {_COLUMNAS} FROM personaje p WHERE p.slug = %s"

_PAGINA_FILAS: Final[str] = (
    f"SELECT {_COLUMNAS} FROM personaje p ORDER BY p.slug LIMIT %s OFFSET %s"
)

_CONTAR_FILAS: Final[str] = "SELECT count(*) AS total FROM personaje"

_CASAS: Final[str] = (
    "SELECT c.nombre, count(p.id) AS personajes"
    " FROM casa c"
    " LEFT JOIN personaje p ON p.casa = c.nombre AND p.borrado_en IS NULL"
    "                       AND f_nombre_propio(p.nombre)"
    " GROUP BY c.nombre"
    " ORDER BY c.nombre"
)

_MEDIOS: Final[str] = f"SELECT {_COLUMNAS_MEDIO} FROM medio m WHERE m.slug = %s ORDER BY m.tipo"

# Alta manual de §4.3: el slug repetido no es un error del driver sino un 409 (§3.2).
_INSERTAR: Final[str] = (
    "INSERT INTO personaje AS p ("
    " slug, potterdb_id, nombre, nombre_original, especie, genero, casa, rol, descripcion,"
    " patronus, alias, varita, varitas, ubicacion, row_hash, campos_editados)"
    " VALUES ("
    " %(slug)s, %(potterdb_id)s, %(nombre)s, %(nombre_original)s, %(especie)s,"
    " %(genero)s, %(casa)s, %(rol)s, %(descripcion)s, %(patronus)s, %(alias)s::text[],"
    " CASE WHEN %(varita_madera)s::text IS NULL"
    "           AND %(varita_nucleo)s::text IS NULL"
    "           AND %(varita_longitud)s::numeric IS NULL"
    "      THEN NULL"
    "      ELSE ROW(%(varita_madera)s::varchar, %(varita_nucleo)s::varchar,"
    "               %(varita_longitud)s::numeric)::tipo_varita"
    " END,"
    " %(varitas)s,"
    " CASE WHEN %(latitud)s::numeric IS NULL THEN NULL"
    "      ELSE ROW(%(latitud)s::numeric, %(longitud)s::numeric,"
    "               %(nombre_lugar)s::varchar)::tipo_ubicacion"
    " END,"
    " %(row_hash)s, %(campos_editados)s::jsonb)"
    " ON CONFLICT (slug) DO NOTHING"
    " RETURNING " + _COLUMNAS
)

_CONTAR: Final[str] = (
    "SELECT count(*) AS total FROM personaje p"
    " WHERE p.borrado_en IS NULL AND f_nombre_propio(p.nombre)"
)

# Lápida de §4.3: la fila sigue para que una reimportación no la resucite (§4.2.1).
_LAPIDA: Final[str] = (
    "UPDATE personaje AS p"
    " SET borrado_en = now(), actualizado_en = now()"
    " WHERE p.slug = %s AND p.borrado_en IS NULL"
    " RETURNING " + _COLUMNAS
)

_BORRAR_MEDIOS: Final[str] = "DELETE FROM medio WHERE slug = %s"

# Publicación de un medio (§4.7): los bytes ya están en data/media; aquí solo la fila.
_MEDIO_UPSERT: Final[str] = (
    "INSERT INTO medio AS m ("
    " slug, tipo, mime, bytes, sha256, ancho, alto, duracion_s, origen, estado, ruta,"
    " poster, codec, bitrate, actualizado_en)"
    " VALUES ("
    " %(slug)s, %(tipo)s, %(mime)s, %(bytes)s, %(sha256)s, %(ancho)s, %(alto)s,"
    " %(duracion_s)s, %(origen)s, 'publicado', %(ruta)s, %(poster)s, %(codec)s,"
    " %(bitrate)s, now())"
    " ON CONFLICT (slug, tipo) DO UPDATE SET"
    " mime = EXCLUDED.mime, bytes = EXCLUDED.bytes, sha256 = EXCLUDED.sha256,"
    " ancho = EXCLUDED.ancho, alto = EXCLUDED.alto, duracion_s = EXCLUDED.duracion_s,"
    " origen = COALESCE(EXCLUDED.origen, m.origen), estado = EXCLUDED.estado,"
    " ruta = EXCLUDED.ruta, poster = EXCLUDED.poster, codec = EXCLUDED.codec,"
    " bitrate = EXCLUDED.bitrate, actualizado_en = now()"
    " RETURNING m.id"
)

# La ficha apunta al fichero publicado; COALESCE deja intacto lo que no cambia.
_ACTUALIZAR_REFS: Final[str] = (
    "UPDATE personaje AS p SET"
    " retrato_ref = COALESCE(%(retrato_ref)s, p.retrato_ref),"
    " video_ref = COALESCE(%(video_ref)s, p.video_ref),"
    " video_duracion_s = COALESCE(%(video_duracion_s)s, p.video_duracion_s),"
    " actualizado_en = now()"
    " WHERE p.slug = %(slug)s AND p.borrado_en IS NULL"
    " RETURNING p.id"
)

_MEDIO_UNO: Final[str] = f"SELECT {_COLUMNAS_MEDIO} FROM medio m WHERE m.slug = %s AND m.tipo = %s"

_BORRAR_MEDIO: Final[str] = (
    "DELETE FROM medio m WHERE m.slug = %s AND m.tipo = %s RETURNING m.ruta, m.poster"
)

_LIMPIAR_RETRATO: Final[str] = (
    "UPDATE personaje AS p SET retrato_ref = NULL, actualizado_en = now()"
    " WHERE p.slug = %s AND p.borrado_en IS NULL"
)

_LIMPIAR_VIDEO: Final[str] = (
    "UPDATE personaje AS p SET video_ref = NULL, video_duracion_s = NULL,"
    " actualizado_en = now() WHERE p.slug = %s AND p.borrado_en IS NULL"
)

# Mantenimiento de §4.6 (#15): verify compara estas filas con BaseX y data/media.
_IDENTIDADES: Final[str] = (
    "SELECT p.slug, p.casa, p.potterdb_id, p.nombre, p.alias, p.vivo, p.campos_editados,"
    " p.retrato_ref, p.video_ref, p.borrado_en IS NOT NULL AS borrado"
    " FROM personaje p ORDER BY p.slug"
)

_TODOS_MEDIOS: Final[str] = f"SELECT {_COLUMNAS_MEDIO} FROM medio m ORDER BY m.slug, m.tipo"

# reconcile solo rellena la huella que falta: nunca sustituye un sha256 ya guardado.
_COMPLETAR_MEDIO: Final[str] = (
    "UPDATE medio AS m SET sha256 = COALESCE(m.sha256, %(sha256)s),"
    " bytes = COALESCE(m.bytes, %(bytes)s), actualizado_en = now()"
    " WHERE m.slug = %(slug)s AND m.tipo = %(tipo)s AND (m.sha256 IS NULL OR m.bytes IS NULL)"
    " RETURNING m.id"
)

# Proyección `vivo` de §4.6: la única columna que la escritura XML recalcula (#13).
_ACTUALIZAR_VIVO: Final[str] = (
    "UPDATE personaje AS p SET vivo = %(vivo)s, actualizado_en = now()"
    " WHERE p.slug = %(slug)s AND p.borrado_en IS NULL AND p.vivo IS DISTINCT FROM %(vivo)s"
    " RETURNING p.id"
)

# Solo columnas conocidas: el parámetro `sort` nunca llega al SQL (§3).
_ORDEN: Final[dict[str, str]] = {
    "nombre": "p.nombre",
    "-nombre": "p.nombre DESC",
    "slug": "p.slug",
    "-slug": "p.slug DESC",
    "actualizado_en": "p.actualizado_en",
    "-actualizado_en": "p.actualizado_en DESC",
}

# --- CSV de personajes (§4.3, #9) -----------------------------------------

# Recorrido completo, borrados incluidos: el CSV exporta `borrado_en` y la ida y vuelta
# tiene que reproducir la tabla, incluidas las lápidas.
_COMPLETAR_DESCRIPCION: Final[str] = (
    "UPDATE personaje SET descripcion = %(texto)s, actualizado_en = now()"
    " WHERE slug = %(slug)s AND borrado_en IS NULL"
    " AND coalesce(btrim(descripcion), '') = ''"
)
_CSV_ORDEN: Final[str] = f"SELECT {_COLUMNAS} FROM personaje p ORDER BY p.id"

# Emparejamiento de una fila del CSV: manda el slug y, si no hay, el potterdb_id.
_BUSCAR_CSV: Final[str] = (
    f"SELECT {_COLUMNAS} FROM personaje p"
    " WHERE p.slug = %(slug)s"
    " OR (%(potterdb_id)s::text IS NOT NULL AND p.potterdb_id = %(potterdb_id)s)"
    " ORDER BY (p.slug = %(slug)s) DESC, p.id"
    " LIMIT 1"
)

# Escribe las 22 columnas que manda el fichero; el id lo sigue poniendo PostgreSQL.
# La marca ya viene resuelta por el servicio, así que aquí no hay CASE por campo.
_GUARDAR_CSV: Final[str] = (
    "INSERT INTO personaje AS p ("
    " slug, nombre, nombre_original, casa, rol, descripcion, vivo, alias, varita, ubicacion,"
    " retrato_ref, video_ref, video_duracion_s, import_id, actualizado_en, row_hash,"
    " borrado_en, campos_editados, potterdb_id, especie, genero, patronus)"
    " VALUES ("
    " %(slug)s, %(nombre)s, %(nombre_original)s, %(casa)s, %(rol)s, %(descripcion)s,"
    " %(vivo)s::boolean, %(alias)s::text[],"
    " CASE WHEN %(varita_madera)s::text IS NULL"
    "           AND %(varita_nucleo)s::text IS NULL"
    "           AND %(varita_longitud)s::numeric IS NULL"
    "      THEN NULL"
    "      ELSE ROW(%(varita_madera)s::varchar, %(varita_nucleo)s::varchar,"
    "               %(varita_longitud)s::numeric)::tipo_varita"
    " END,"
    " CASE WHEN %(latitud)s::numeric IS NULL THEN NULL"
    "      ELSE ROW(%(latitud)s::numeric, %(longitud)s::numeric,"
    "               %(nombre_lugar)s::varchar)::tipo_ubicacion"
    " END,"
    " %(retrato_ref)s, %(video_ref)s, %(video_duracion_s)s::smallint, %(import_id)s,"
    " COALESCE(%(actualizado_en)s::timestamptz, now()), %(row_hash)s,"
    " %(borrado_en)s::timestamptz, %(campos_editados)s::jsonb, %(potterdb_id)s,"
    " %(especie)s, %(genero)s, %(patronus)s)"
    " ON CONFLICT (slug) DO UPDATE SET"
    " potterdb_id = EXCLUDED.potterdb_id,"
    " nombre = EXCLUDED.nombre,"
    " nombre_original = EXCLUDED.nombre_original,"
    " casa = EXCLUDED.casa,"
    " rol = EXCLUDED.rol,"
    " descripcion = EXCLUDED.descripcion,"
    " vivo = EXCLUDED.vivo,"
    " alias = EXCLUDED.alias,"
    " varita = EXCLUDED.varita,"
    " ubicacion = EXCLUDED.ubicacion,"
    " retrato_ref = EXCLUDED.retrato_ref,"
    " video_ref = EXCLUDED.video_ref,"
    " video_duracion_s = EXCLUDED.video_duracion_s,"
    " import_id = EXCLUDED.import_id,"
    " actualizado_en = EXCLUDED.actualizado_en,"
    " row_hash = EXCLUDED.row_hash,"
    " borrado_en = EXCLUDED.borrado_en,"
    " campos_editados = EXCLUDED.campos_editados,"
    " especie = EXCLUDED.especie,"
    " genero = EXCLUDED.genero,"
    " patronus = EXCLUDED.patronus"
    " RETURNING p.id"
)

_VACIAR_PERSONAJES: Final[str] = "DELETE FROM personaje"

_INICIAR_IMPORTACION: Final[str] = (
    "INSERT INTO importacion (id, paginas, estado) VALUES (%(id)s, 0, 'en_curso')"
)

#: Un único `en_curso` en toda la base, no un cerrojo por proceso (migración 007).
_ABANDONAR_IMPORTACIONES: Final[str] = (
    "UPDATE importacion SET estado = 'error', error = 'INTERRUPTED', terminada_en = now()"
    " WHERE estado = 'en_curso'"
    " AND iniciada_en < now() - make_interval(mins => %(minutos)s)"
)

_CASA_EXISTE: Final[str] = "SELECT 1 AS existe FROM casa WHERE nombre = %s"


_CERRAR_IMPORTACION: Final[str] = (
    "UPDATE importacion SET terminada_en = now(), paginas = %(paginas)s,"
    " altas = %(altas)s, actualizaciones = %(actualizaciones)s,"
    " conservados_por_edicion = %(conservados)s,"
    " conservados_relational = %(conservados)s, conservados_xml = 0,"
    " descartes = %(descartes)s,"
    " lapsus = %(lapidas)s, duracion_ms = %(duracion_ms)s, estado = %(estado)s,"
    " error = NULL"
    " WHERE id = %(id)s"
)

# Cierre tras el paso de BaseX: suma lo que ha conservado la marca del documento.
_FINALIZAR_IMPORTACION: Final[str] = (
    "UPDATE importacion SET conservados_xml = %(xml)s,"
    " conservados_por_edicion = conservados_por_edicion + %(xml)s,"
    " estado = 'ok', terminada_en = now()"
    " WHERE id = %(id)s AND estado = 'en_curso'"
)

_COLUMNAS_IMPORTACION: Final[str] = (
    "id, iniciada_en, terminada_en, paginas, altas, actualizaciones,"
    " conservados_por_edicion, conservados_relational, conservados_xml,"
    " descartes, lapsus, duracion_ms, estado, error"
)

_LISTAR_IMPORTACIONES: Final[str] = (
    f"SELECT {_COLUMNAS_IMPORTACION} FROM importacion"
    " ORDER BY iniciada_en DESC, id LIMIT %s OFFSET %s"
)

_CONTAR_IMPORTACIONES: Final[str] = "SELECT count(*) AS total FROM importacion"

# Informe de GET /imports/{id} (§3): los contadores que dejó la última pasada.
_IMPORTACION: Final[str] = f"SELECT {_COLUMNAS_IMPORTACION} FROM importacion WHERE id = %s"

# Solo se cierra la que estaba en curso: no se pisa un informe ya terminado. El código
# de error viaja al informe de GET /imports/{id} sin mensajes con secretos del driver.
_MARCAR_ERROR: Final[str] = (
    "UPDATE importacion SET terminada_en = now(), estado = 'error', error = %(error)s"
    " WHERE id = %(id)s AND estado = 'en_curso'"
)


def _numero(valor: Any) -> float | None:
    """Convierte numeric/Decimal a float sin arrastrar el tipo del driver."""

    return None if valor is None else float(valor)


def _marcas(valor: Any) -> list[CampoEditado]:
    """Normaliza `campos_editados`, que admite objetos y cadenas sueltas."""

    if not isinstance(valor, list):
        return []
    marcas: list[CampoEditado] = []
    for elemento in valor:
        if isinstance(elemento, str):
            marcas.append(CampoEditado(campo=elemento))
        elif isinstance(elemento, Mapping):
            marcas.append(CampoEditado.model_validate(dict(elemento)))
    return marcas


def _varita(fila: Mapping[str, Any]) -> Varita | None:
    """Recompone el compuesto `varita`; si las tres columnas son nulas, no hay varita."""

    madera = fila.get("varita_madera")
    nucleo = fila.get("varita_nucleo")
    longitud = _numero(fila.get("varita_longitud_cm"))
    if madera is None and nucleo is None and longitud is None:
        return None
    return Varita(madera=madera, nucleo=nucleo, longitud_cm=longitud)


def _ubicacion(fila: Mapping[str, Any]) -> Ubicacion | None:
    """Recompone el compuesto `ubicacion`; exige latitud, longitud y lugar a la vez."""

    latitud = _numero(fila.get("latitud"))
    longitud = _numero(fila.get("longitud"))
    nombre_lugar = fila.get("nombre_lugar")
    if latitud is None or longitud is None or nombre_lugar is None:
        return None
    return Ubicacion(latitud=latitud, longitud=longitud, nombre_lugar=str(nombre_lugar))


def a_personaje(fila: Mapping[str, Any]) -> Personaje:
    """Traduce una fila de `personaje` al modelo, descomponiendo los compuestos."""

    return Personaje(
        id=int(fila["id"]),
        slug=str(fila["slug"]),
        potterdb_id=fila.get("potterdb_id"),
        nombre=str(fila["nombre"]),
        nombre_original=fila.get("nombre_original"),
        especie=fila.get("especie"),
        genero=fila.get("genero"),
        casa=fila.get("casa"),
        rol=fila.get("rol"),
        descripcion=fila.get("descripcion"),
        patronus=fila.get("patronus"),
        vivo=fila.get("vivo"),
        alias=list(fila.get("alias") or []),
        varita=_varita(fila),
        varitas=fila.get("varitas"),
        ubicacion=_ubicacion(fila),
        retrato_ref=fila.get("retrato_ref"),
        video_ref=fila.get("video_ref"),
        video_duracion_s=fila.get("video_duracion_s"),
        import_id=fila.get("import_id"),
        actualizado_en=fila["actualizado_en"],
        row_hash=str(fila["row_hash"]),
        borrado_en=fila.get("borrado_en"),
        campos_editados=_marcas(fila.get("campos_editados")),
    )


def _marcas_json(
    actuales: Sequence[CampoEditado],
    nuevos: Sequence[str],
    autor: str | None,
) -> str:
    """Fusiona las marcas sin duplicar el campo y sin perder las anteriores."""

    marcas = [marca for marca in actuales if marca.campo not in nuevos]
    marcas.extend(CampoEditado(campo=campo, autor=autor) for campo in nuevos)
    return json.dumps(
        [marca.model_dump(mode="json", exclude_none=True) for marca in marcas],
        ensure_ascii=False,
    )


def _asignaciones_fuente(valores: Mapping[str, Any]) -> tuple[list[str], dict[str, Any]]:
    """`SET` de columnas de fuente; las claves vienen siempre de `CAMPOS_FUENTE`."""

    asignaciones: list[str] = []
    parametros: dict[str, Any] = {}
    for campo, valor in valores.items():
        if campo == "varita":
            asignaciones.append(
                "varita = CASE WHEN %(varita_madera)s::text IS NULL"
                " AND %(varita_nucleo)s::text IS NULL"
                " AND %(varita_longitud)s::numeric IS NULL THEN NULL"
                " ELSE ROW(%(varita_madera)s::varchar, %(varita_nucleo)s::varchar,"
                " %(varita_longitud)s::numeric)::tipo_varita END"
            )
            varita = None if valor is None else Varita.model_validate(valor)
            parametros["varita_madera"] = varita.madera if varita else None
            parametros["varita_nucleo"] = varita.nucleo if varita else None
            parametros["varita_longitud"] = varita.longitud_cm if varita else None
        elif campo == "alias":
            asignaciones.append("alias = %(alias)s::text[]")
            parametros["alias"] = valor
        else:
            asignaciones.append(f"{campo} = %({campo})s")
            parametros[campo] = valor
    return asignaciones, parametros


def _campos_editados(fila: Mapping[str, Any] | None) -> tuple[str, ...]:
    """Nombres de los campos marcados como editados a mano en la fila (o tupla vacía)."""

    if fila is None:
        return ()
    return tuple(marca.campo for marca in _marcas(fila.get("campos_editados")))


def _parametros_csv(fila: FichaCsv, import_id: UUID) -> dict[str, Any]:
    """Fila del CSV → parámetros de la sentencia, con los compuestos descompuestos.

    `import_id` es siempre el de esta importación: la procedencia de la escritura la
    pone el servidor, no el fichero, para que no dependa de que venga de esta API.
    """

    varita = fila.varita
    ubicacion = fila.ubicacion
    return {
        "slug": fila.slug,
        "nombre": fila.nombre,
        "nombre_original": fila.nombre_original,
        "casa": fila.casa,
        "rol": fila.rol,
        "descripcion": fila.descripcion,
        "vivo": fila.vivo,
        "alias": fila.alias,
        "varitas": fila.varitas,
        "varita_madera": varita.madera if varita else None,
        "varita_nucleo": varita.nucleo if varita else None,
        "varita_longitud": varita.longitud_cm if varita else None,
        "latitud": ubicacion.latitud if ubicacion else None,
        "longitud": ubicacion.longitud if ubicacion else None,
        "nombre_lugar": ubicacion.nombre_lugar if ubicacion else None,
        "retrato_ref": fila.retrato_ref,
        "video_ref": fila.video_ref,
        "video_duracion_s": fila.video_duracion_s,
        "import_id": import_id,
        "actualizado_en": fila.actualizado_en,
        "row_hash": fila.row_hash,
        "borrado_en": fila.borrado_en,
        "campos_editados": json.dumps(
            [marca.model_dump(mode="json", exclude_none=True) for marca in fila.campos_editados],
            ensure_ascii=False,
        ),
        "potterdb_id": fila.potterdb_id,
        "especie": fila.especie,
        "genero": fila.genero,
        "patronus": fila.patronus,
    }


# --- búsqueda de §4.3 -------------------------------------------------------

#: Más términos que esto no es una búsqueda: es una consulta abusiva.
_MAX_TERMINOS: Final[int] = 6

#: La forma canónica la calcula PostgreSQL (`f_busqueda`, migración 008): minúsculas, sin
#: tildes y con cada símbolo como separador. La consulta se normaliza con esa misma
#: función, así que no hay dos reglas que puedan discrepar (õ, ß, ø, comillas…).
_CANONICO: Final[str] = "SELECT btrim(f_busqueda(%(q)s)) AS canonico"

#: Nombre solo si es propio: las fichas descriptivas de la fuente («…who congratulated
#: Harry Potter») no cuentan como nombre del personaje (migración 010).
_HAYSTACK_NOMBRE: Final[str] = "f_busqueda_nombre(p.nombre)"

#: Alias sin la nota de quién lo usa: «Harry (by family)» se busca por «harry», no por
#: «family», y un alias prestado no cuenta (migración 009).
_HAYSTACK_ALIAS: Final[str] = "f_busqueda_alias(p.alias)"


def _condicion_busqueda(terminos: Sequence[str]) -> tuple[list[str], dict[str, Any]]:
    """Cada término debe empezar una palabra del nombre propio o de un alias (§4.3).

    El patrón es «% término%»: el espacio delante exige principio de palabra, así que
    «harry» no casa dentro de otra palabra ni en descripciones de la fuente. Sin términos
    (solo signos) no se devuelve todo: la condición es FALSE.
    """

    if not terminos:
        return ["FALSE"], {}
    # Una ficha con nombre descriptivo no es un personaje del anuario para el buscador,
    # aunque un alias coincida: el nombre vacío de f_busqueda_nombre() solo quita el
    # nombre, así que la ficha se descarta aquí.
    condiciones: list[str] = ["f_nombre_propio(p.nombre)"]
    parametros: dict[str, Any] = {}
    for indice, termino in enumerate(terminos):
        clave = f"termino_{indice}"
        condiciones.append(
            f"({_HAYSTACK_NOMBRE} LIKE %({clave})s OR {_HAYSTACK_ALIAS} LIKE %({clave})s)"
        )
        parametros[clave] = f"% {termino}%"
    return condiciones, parametros


def _orden_relevancia(terminos: Sequence[str]) -> tuple[str, dict[str, Any]]:
    """Nombre exacto, nombre que empieza por el primer término, palabra del nombre, resto."""

    exacto = " ".join(terminos)
    primero = terminos[0]
    expresion = (
        f"CASE WHEN {_HAYSTACK_NOMBRE} = %(exacto)s THEN 0"
        f" WHEN {_HAYSTACK_NOMBRE} LIKE %(prefijo)s THEN 1"
        f" WHEN {_HAYSTACK_NOMBRE} LIKE %(palabra)s THEN 2 ELSE 3 END"
    )
    parametros: dict[str, Any] = {
        "exacto": f" {exacto} ",
        "prefijo": f" {primero}%",
        "palabra": f"% {primero}%",
    }
    return expresion, parametros


def _filtros(
    casa: str | None,
    rol: str | None,
    terminos: Sequence[str] | None,
) -> tuple[list[str], dict[str, Any]]:
    """Condiciones de §4.3 compartidas por el listado paginado y su total."""

    condiciones: list[str] = []
    parametros: dict[str, Any] = {}
    if casa is not None:
        condiciones.append("p.casa = %(casa)s")
        parametros["casa"] = casa
    if rol is not None:
        # La columna es texto libre: las filas antiguas guardan «Estudiante» o
        # «Profesora». Se comparan todas las variantes conocidas sin tocar los datos.
        condiciones.append("lower(p.rol) = ANY(%(rol)s)")
        parametros["rol"] = variantes_rol(rol)
    if terminos is not None:
        # Nombre y alias, por palabra o prefijo de palabra; el slug queda fuera
        # porque se deriva del nombre y solo añadía ruido.
        condiciones_q, parametros_q = _condicion_busqueda(terminos)
        condiciones.extend(condiciones_q)
        parametros |= parametros_q
    return condiciones, parametros


def a_informe(fila: Mapping[str, Any]) -> InformeImportacion:
    """Fila de `importacion` → informe de §4.2 (`lapsus` es la columna de las lápidas)."""

    return InformeImportacion(
        import_id=fila["id"],
        estado=str(fila.get("estado") or "en_curso"),
        iniciada_en=fila["iniciada_en"],
        terminada_en=fila.get("terminada_en"),
        paginas=int(fila.get("paginas") or 0),
        altas=int(fila.get("altas") or 0),
        actualizaciones=int(fila.get("actualizaciones") or 0),
        conservados_por_edicion=int(fila.get("conservados_por_edicion") or 0),
        conservados_por_almacen=ConservadosPorAlmacen(
            relational=int(fila.get("conservados_relational") or 0),
            xml=int(fila.get("conservados_xml") or 0),
        ),
        descartes=int(fila.get("descartes") or 0),
        lapidas=int(fila.get("lapsus") or 0),
        duracion_ms=fila.get("duracion_ms"),
        error=fila.get("error"),
    )


def _huella(datos: PersonajeNuevo) -> str:
    """row_hash de §4.2: solo los campos de fuente, en orden canónico."""

    contenido = datos.model_dump(mode="json", include=set(CAMPOS_FUENTE))
    serializado = json.dumps(contenido, ensure_ascii=False, sort_keys=True)
    return hashlib.sha256(serializado.encode("utf-8")).hexdigest()


def _parametros_alta(
    datos: PersonajeNuevo,
    *,
    row_hash: str,
    editados: Sequence[str],
    autor: str | None,
) -> dict[str, Any]:
    """Alta manual → parámetros del INSERT, con el compuesto ya descompuesto."""

    varita = datos.varita
    ubicacion = datos.ubicacion
    return {
        "slug": datos.slug,
        "potterdb_id": datos.potterdb_id,
        "nombre": datos.nombre,
        "nombre_original": datos.nombre_original,
        "especie": datos.especie,
        "genero": datos.genero,
        "casa": datos.casa,
        "rol": datos.rol,
        "descripcion": datos.descripcion,
        "patronus": datos.patronus,
        "alias": datos.alias,
        "varitas": datos.varitas,
        "varita_madera": varita.madera if varita else None,
        "varita_nucleo": varita.nucleo if varita else None,
        "varita_longitud": varita.longitud_cm if varita else None,
        "latitud": ubicacion.latitud if ubicacion else None,
        "longitud": ubicacion.longitud if ubicacion else None,
        "nombre_lugar": ubicacion.nombre_lugar if ubicacion else None,
        "row_hash": row_hash,
        "campos_editados": _marcas_json([], editados, autor),
    }


class RepositorioPostgres:
    """Acceso a PostgreSQL 16 con SQL explícito y tipos compuestos."""

    def __init__(self, conexion: Conexion) -> None:
        """Usa la conexión de la petición: el repositorio no abre ni confirma transacciones."""

        self._conexion = conexion
        #: Términos ya normalizados por la base, por consulta: el listado y su total
        #: comparten la misma lista sin repetir la petición a PostgreSQL.
        self._terminos: dict[str, list[str]] = {}

    def _palabras(self, q: str) -> list[str]:
        """Palabras de la consulta en la forma canónica de `f_busqueda` (§4.3).

        Normaliza PostgreSQL, no Python: la consulta y las columnas pasan por la misma
        función, así que un símbolo o una tilde no se interpretan de dos maneras.
        """

        if q not in self._terminos:
            fila = self._fila(_CANONICO, {"q": q})
            texto = "" if fila is None else str(fila.get("canonico") or "")
            self._terminos[q] = texto.split()[:_MAX_TERMINOS]
        return self._terminos[q]

    # -- lectura ------------------------------------------------------------

    def listar(
        self,
        *,
        casa: str | None = None,
        rol: str | None = None,
        q: str | None = None,
        limite: int = 20,
        desde: int = 0,
        orden: str = "nombre",
    ) -> list[Personaje]:
        """Listado con los filtros de §4.3; nunca devuelve filas con borrado_en."""

        terminos = None if q is None else self._palabras(q)
        condiciones, parametros = _filtros(casa, rol, terminos)
        consulta = _LISTAR_BASE
        if condiciones:
            consulta = f"{consulta} AND {' AND '.join(condiciones)}"
        columna = _ORDEN.get(orden, "p.nombre")
        if terminos:
            # Con texto manda la relevancia y, dentro de ella, el orden pedido.
            relevancia, parametros_orden = _orden_relevancia(terminos)
            columna = f"{relevancia}, {columna}"
            parametros |= parametros_orden
        consulta = f"{consulta} ORDER BY {columna}, p.id LIMIT %(limite)s OFFSET %(desde)s"
        parametros |= {"limite": limite, "desde": desde}
        return [a_personaje(fila) for fila in self._filas(consulta, parametros)]

    def contar(
        self,
        *,
        casa: str | None = None,
        rol: str | None = None,
        q: str | None = None,
    ) -> int:
        """Total de filas vivas con los mismos filtros que el listado (§3)."""

        terminos = None if q is None else self._palabras(q)
        condiciones, parametros = _filtros(casa, rol, terminos)
        consulta = _CONTAR
        if condiciones:
            consulta = f"{consulta} AND {' AND '.join(condiciones)}"
        fila = self._fila(consulta, parametros)
        return 0 if fila is None else int(fila["total"])

    def exigir_casa(self, casa: str) -> None:
        """404 HOUSE_NOT_FOUND si la casa no está en el catálogo (la FK daría 409)."""

        if self._fila(_CASA_EXISTE, [casa]) is None:
            raise HouseNotFoundError(f"No existe la casa «{casa}»")

    def detalle(self, slug: str) -> Personaje:
        """Ficha de un personaje vivo; los borrados no existen para la API."""

        fila = self._fila(_DETALLE, [slug])
        if fila is None:
            raise CharacterNotFoundError(f"No hay personaje con slug «{slug}»")
        return a_personaje(fila)

    def casas(self) -> list[Casa]:
        """Las cuatro casas con su número de personajes vivos."""

        return [
            Casa(nombre=str(fila["nombre"]), personajes=int(fila["personajes"]))
            for fila in self._filas(_CASAS)
        ]

    def medios(self, slug: str) -> list[dict[str, Any]]:
        """Metadatos de los medios del personaje (§4.7)."""

        self.detalle(slug)
        return [dict(fila) for fila in self._filas(_MEDIOS, [slug])]

    def por_lugar(self, lugar: str) -> list[LugarPersonaje]:
        """Q1: personajes de un lugar, sin JOIN."""

        return [
            LugarPersonaje(
                nombre=str(fila["nombre"]),
                lugar=str(fila["lugar"]),
                latitud_redondeada=_numero(fila["latitud_redondeada"]),
            )
            for fila in self._filas(_Q1, [lugar])
        ]

    def por_alias(self, alias: str) -> list[Personaje]:
        """Q2: alias tratado como conjunto, resuelto por el GIN."""

        return [a_personaje(fila) for fila in self._filas(_Q2, [alias])]

    def por_ubicacion(self, ubicacion: Ubicacion) -> list[Personaje]:
        """Q3: igualdad del compuesto completo como una sola unidad."""

        parametros = [ubicacion.latitud, ubicacion.longitud, ubicacion.nombre_lugar]
        return [a_personaje(fila) for fila in self._filas(_Q3, parametros)]

    # -- escritura ----------------------------------------------------------

    def actualizar_ubicacion(self, slug: str, ubicacion: Ubicacion) -> Personaje:
        """Q4: sustituye el compuesto entero y devuelve el lugar escrito."""

        fila = self._fila(
            _Q4,
            {
                "slug": slug,
                "latitud": ubicacion.latitud,
                "longitud": ubicacion.longitud,
                "nombre_lugar": ubicacion.nombre_lugar,
            },
        )
        if fila is None:
            raise CharacterNotFoundError(f"No hay personaje con slug «{slug}»")
        return a_personaje(fila)

    def renombrar_lugar(self, slug: str, nombre_lugar: str) -> Personaje:
        """Q5: cambia solo el nombre del lugar conservando latitud y longitud."""

        fila = self._fila(_Q5, {"slug": slug, "nombre_lugar": nombre_lugar})
        if fila is None:
            raise CharacterNotFoundError(
                f"No hay personaje con slug «{slug}» y ubicación que renombrar",
            )
        return a_personaje(fila)

    def parchear(
        self,
        slug: str,
        cambios: PersonajePatch,
        *,
        autor: str | None = None,
    ) -> Personaje:
        """Escribe los campos de fuente y los marca en la misma sentencia (§4.2.2)."""

        actual = self.detalle(slug)
        enviados = cambios.model_dump(exclude_unset=True)
        if not enviados:
            return actual

        nuevos = [campo for campo in CAMPOS_FUENTE if campo in enviados]
        asignaciones, parametros = _asignaciones_fuente({c: enviados[c] for c in nuevos})
        parametros["slug"] = slug

        # Campos operativos: no son de fuente, así que se escriben sin marca. La fuente
        # nunca los pisa (`COALESCE(EXCLUDED.rol, p.rol)`), y el PATCH los admite con las
        # mismas longitudes que POST.
        for campo in ("rol", "descripcion"):
            if campo in enviados:
                asignaciones.append(f"{campo} = %({campo})s")
                parametros[campo] = enviados[campo]
        if "ubicacion" in enviados:
            valor_ubicacion = enviados["ubicacion"]
            ubicacion = (
                None if valor_ubicacion is None else Ubicacion.model_validate(valor_ubicacion)
            )
            asignaciones.append(
                "ubicacion = CASE WHEN %(latitud)s::numeric IS NULL THEN NULL"
                " ELSE ROW(%(latitud)s::numeric, %(longitud)s::numeric,"
                " %(nombre_lugar)s::varchar)::tipo_ubicacion END"
            )
            parametros["latitud"] = ubicacion.latitud if ubicacion else None
            parametros["longitud"] = ubicacion.longitud if ubicacion else None
            parametros["nombre_lugar"] = ubicacion.nombre_lugar if ubicacion else None

        parametros["campos_editados"] = _marcas_json(actual.campos_editados, nuevos, autor)
        asignaciones.append("campos_editados = %(campos_editados)s::jsonb")

        consulta = (
            "UPDATE personaje AS p SET " + ", ".join(asignaciones) + ", actualizado_en = now()"
            " WHERE p.slug = %(slug)s AND p.borrado_en IS NULL"
            " RETURNING " + _COLUMNAS
        )
        fila = self._fila(consulta, parametros)
        if fila is None:
            raise CharacterNotFoundError(f"No hay personaje con slug «{slug}»")
        return a_personaje(fila)

    def restaurar(self, slug: str, fuente: FichaFuente, campos: Sequence[str]) -> Personaje:
        """Escribe el valor de la fuente y retira la marca de esos campos (§4.2.2)."""

        actual = self.detalle(slug)
        origen = fuente.model_dump()
        elegidos = [campo for campo in CAMPOS_FUENTE if campo in campos]
        if not elegidos:
            return actual
        asignaciones, parametros = _asignaciones_fuente({c: origen[c] for c in elegidos})
        restantes = [marca for marca in actual.campos_editados if marca.campo not in elegidos]
        parametros["slug"] = slug
        parametros["campos_editados"] = _marcas_json(restantes, [], None)
        asignaciones.append("campos_editados = %(campos_editados)s::jsonb")
        fila = self._fila(
            "UPDATE personaje AS p SET " + ", ".join(asignaciones) + ", actualizado_en = now()"
            " WHERE p.slug = %(slug)s AND p.borrado_en IS NULL"
            " RETURNING " + _COLUMNAS,
            parametros,
        )
        if fila is None:
            raise CharacterNotFoundError(f"No hay personaje con slug «{slug}»")
        return a_personaje(fila)

    def fila_personaje(self, slug: str) -> Personaje | None:
        """Fila tal cual, lápidas incluidas: la vista de la capa relational y del CSV."""

        fila = self._fila(_FILA_CAPA, [slug])
        return None if fila is None else a_personaje(fila)

    def pagina_filas(self, *, limite: int, desde: int) -> list[Personaje]:
        """Filas de la tabla personaje por slug, lápidas incluidas."""

        return [a_personaje(fila) for fila in self._filas(_PAGINA_FILAS, [limite, desde])]

    def contar_filas(self) -> int:
        """Número de filas de la tabla personaje, lápidas incluidas."""

        fila = self._fila(_CONTAR_FILAS)
        return 0 if fila is None else int(fila["total"])

    def crear(self, datos: PersonajeNuevo, *, autor: str | None = None) -> Personaje:
        """Alta de §4.3: devuelve la ficha creada o SLUG_ALREADY_EXISTS.

        Los campos de fuente que llegan en el alta quedan marcados en `campos_editados`
        (§4.2.2): los escribió una persona, así que la importación no debe pisarlos.
        """

        enviados = datos.model_dump(exclude_unset=True)
        editados = [campo for campo in CAMPOS_FUENTE if campo in enviados]
        fila = self._fila(
            _INSERTAR,
            _parametros_alta(datos, row_hash=_huella(datos), editados=editados, autor=autor),
        )
        if fila is None:
            raise SlugAlreadyExistsError(f"Ya existe un personaje con slug «{datos.slug}»")
        return a_personaje(fila)

    def borrar(self, slug: str) -> Personaje:
        """Lápida de §4.3: escribe `borrado_en` y devuelve la ficha ya borrada."""

        fila = self._fila(_LAPIDA, [slug])
        if fila is None:
            raise CharacterNotFoundError(f"No hay personaje vivo con slug «{slug}»")
        return a_personaje(fila)

    def upsert(
        self,
        ficha: FichaFuente,
        *,
        import_id: UUID | None = None,
    ) -> ResultadoUpsert:
        """Importa una ficha: empareja por potterdb_id, adopta por slug y no resucita."""

        slug_fuente = ficha.slug
        actual = self._fila(
            _BUSCAR,
            {"potterdb_id": ficha.potterdb_id, "slug": ficha.slug},
        )

        # PotterDB regenera los ids de sus recursos. Si la fila se emparejó por slug y
        # guarda un `potterdb_id` de otra generación, es el mismo personaje: se
        # reidentifica en su sitio en vez de duplicarlo con un id nuevo.
        if actual is not None and actual.get("potterdb_id") not in (None, ficha.potterdb_id):
            self._fila(
                _REIDENTIFICAR,
                {"id": actual["id"], "potterdb_id": ficha.potterdb_id},
            )

        if actual is not None and actual["borrado_en"] is not None:
            return ResultadoUpsert(
                accion="descartado",
                id=int(actual["id"]),
                slug=str(actual["slug"]),
                potterdb_id=actual.get("potterdb_id"),
                slug_fuente=slug_fuente,
                slug_cambia=str(actual["slug"]) != slug_fuente,
            )

        editados = _campos_editados(actual)
        conservados = [campo for campo in CAMPOS_FUENTE if campo in editados]

        if actual is not None and actual["potterdb_id"] is None:
            self._fila(
                _ADOPTAR,
                {"id": actual["id"], "potterdb_id": ficha.potterdb_id},
            )

        if actual is not None and actual["row_hash"] == ficha.row_hash:
            return ResultadoUpsert(
                accion="sin_cambios",
                id=int(actual["id"]),
                slug=str(actual["slug"]),
                potterdb_id=ficha.potterdb_id,
                slug_fuente=slug_fuente,
                slug_cambia=str(actual["slug"]) != slug_fuente,
                campos_conservados=conservados,
            )

        fila = self._fila(
            _UPSERT,
            self._parametros(ficha, editados=editados, import_id=import_id),
        )
        if fila is None:
            raise DBIntegrityError("La importación no devolvió la fila escrita")

        personaje = a_personaje(fila)
        return ResultadoUpsert(
            accion="alta" if actual is None else "actualizacion",
            id=personaje.id,
            slug=personaje.slug,
            potterdb_id=personaje.potterdb_id,
            slug_fuente=slug_fuente,
            slug_cambia=personaje.slug != slug_fuente,
            campos_conservados=conservados,
        )

    # -- CSV de personajes (§4.3, #9) ---------------------------------------

    def personajes(self, tamano: int = 500) -> Iterator[Personaje]:
        """Recorre toda la tabla en lotes, borrados incluidos, para el CSV de §4.3."""

        cursor = self._conexion.cursor()
        try:
            cursor.execute(_CSV_ORDEN)
            while True:
                filas = cursor.fetchmany(tamano)
                if not filas:
                    return
                for fila in filas:
                    if isinstance(fila, Mapping):
                        yield a_personaje(fila)
        finally:
            cursor.close()

    def buscar_para_csv(self, slug: str, potterdb_id: str | None = None) -> Personaje | None:
        """Fila con la que empareja una fila del CSV, o None si es un alta."""

        fila = self._fila(_BUSCAR_CSV, {"slug": slug, "potterdb_id": potterdb_id})
        return None if fila is None else a_personaje(fila)

    def guardar_csv(self, fila: FichaCsv, *, import_id: UUID) -> None:
        """Escribe la fila del CSV tal cual; la marca la resuelve antes el servicio."""

        if self._fila(_GUARDAR_CSV, _parametros_csv(fila, import_id)) is None:
            raise DBIntegrityError("La importación del CSV no devolvió la fila escrita")

    def completar_descripcion(self, slug: str, texto: str) -> bool:
        """Escribe la descripción solo si está vacía; devuelve si ha cambiado la fila.

        `descripcion` es un campo propio: no entra en `row_hash` y la importación no la
        toca, así que un texto escrito a mano siempre manda.
        """

        cursor = self._conexion.cursor()
        try:
            cursor.execute(_COMPLETAR_DESCRIPCION, {"slug": slug, "texto": texto})
            return bool(cursor.rowcount)
        finally:
            cursor.close()

    def vaciar_personajes(self) -> None:
        """Modo empty: deja la tabla sin filas antes de cargar el fichero entero."""

        self._ejecutar(_VACIAR_PERSONAJES)

    def borrar_medios(self, slug: str) -> None:
        """Retira los metadatos de los medios del personaje borrado (§4.3)."""

        self._ejecutar(_BORRAR_MEDIOS, [slug])

    def actualizar_vivo(self, slug: str, vivo: bool | None) -> bool:
        """Recalcula la proyección `vivo` desde la muerte del documento XML (§4.6).

        No marca el campo: `vivo` no es de fuente ni editable, se deriva. Devuelve False si
        no había nada que cambiar o la fila no está viva.
        """

        return self._fila(_ACTUALIZAR_VIVO, {"slug": slug, "vivo": vivo}) is not None

    def identidades(self) -> list[IdentidadFila]:
        """(slug, casa, potterdb_id) y lo que verify necesita de cada fila, borrados incluidos."""

        return [
            IdentidadFila(
                slug=str(fila["slug"]),
                casa=fila.get("casa"),
                potterdb_id=fila.get("potterdb_id"),
                nombre=str(fila["nombre"]),
                alias=list(fila.get("alias") or []),
                vivo=fila.get("vivo"),
                campos_editados=[m.campo for m in _marcas(fila.get("campos_editados"))],
                borrado=bool(fila.get("borrado")),
                retrato_ref=fila.get("retrato_ref"),
                video_ref=fila.get("video_ref"),
            )
            for fila in self._filas(_IDENTIDADES)
        ]

    def todos_medios(self) -> list[dict[str, Any]]:
        """Metadatos de todos los medios (§4.7 y capa binary de /sources)."""

        return [dict(fila) for fila in self._filas(_TODOS_MEDIOS)]

    # -- medios (§4.7) ------------------------------------------------------

    def guardar_medio(
        self,
        *,
        slug: str,
        tipo: str,
        mime: str,
        bytes_: int,
        sha256: str,
        ancho: int | None,
        alto: int | None,
        duracion_s: int | None,
        origen: str | None,
        ruta: str,
        poster: str | None,
        codec: str | None,
        bitrate: int | None,
    ) -> None:
        """Publica la fila del medio; los bytes ya están en data/media con os.replace."""

        parametros = {
            "slug": slug,
            "tipo": tipo,
            "mime": mime,
            "bytes": bytes_,
            "sha256": sha256,
            "ancho": ancho,
            "alto": alto,
            "duracion_s": duracion_s,
            "origen": origen,
            "ruta": ruta,
            "poster": poster,
            "codec": codec,
            "bitrate": bitrate,
        }
        if self._fila(_MEDIO_UPSERT, parametros) is None:
            raise DBIntegrityError("La fila del medio no se pudo escribir")

    def actualizar_referencias(
        self,
        slug: str,
        *,
        retrato_ref: str | None = None,
        video_ref: str | None = None,
        video_duracion_s: int | None = None,
    ) -> bool:
        """Apunta la ficha al fichero recién publicado (§4.7)."""

        fila = self._fila(
            _ACTUALIZAR_REFS,
            {
                "slug": slug,
                "retrato_ref": retrato_ref,
                "video_ref": video_ref,
                "video_duracion_s": video_duracion_s,
            },
        )
        if fila is None:
            raise CharacterNotFoundError(f"No hay personaje vivo con slug «{slug}»")
        return True

    def medio(self, slug: str, tipo: str) -> dict[str, Any] | None:
        """Fila de `medio` (ruta, mime y sha256) o None si no existe."""

        fila = self._fila(_MEDIO_UNO, [slug, tipo])
        return None if fila is None else dict(fila)

    def borrar_medio(self, slug: str, tipo: str) -> dict[str, Any] | None:
        """Elimina la fila y devuelve sus rutas para retirar los ficheros."""

        fila = self._fila(_BORRAR_MEDIO, [slug, tipo])
        return None if fila is None else dict(fila)

    def limpiar_referencias(self, slug: str, tipo: str) -> None:
        """Quita de la ficha la referencia del medio borrado."""

        self._ejecutar(_LIMPIAR_VIDEO if tipo == "video" else _LIMPIAR_RETRATO, [slug])

    def completar_medio(self, slug: str, tipo: str, *, sha256: str, bytes_: int) -> bool:
        """Rellena sha256 y bytes de un medio que no los tiene; nunca los sustituye."""

        parametros = {"slug": slug, "tipo": tipo, "sha256": sha256, "bytes": bytes_}
        return self._fila(_COMPLETAR_MEDIO, parametros) is not None

    def iniciar_importacion(self, import_id: UUID) -> None:
        """Registra la importación; el índice único parcial da el 409 entre procesos.

        No hay cerrojo en memoria: dos workers o contenedores comparten la misma fila
        `en_curso`, y el segundo INSERT choca contra el índice y se traduce a 409.
        """

        cursor = self._conexion.cursor()
        try:
            cursor.execute(_INICIAR_IMPORTACION, {"id": import_id})
        except psycopg.errors.UniqueViolation as exc:
            raise ImportInProgressError() from exc
        except psycopg.errors.IntegrityError as exc:
            raise DBIntegrityError() from exc
        finally:
            cursor.close()

    def abandonar_importaciones_colgadas(self, minutos: int = 120) -> int:
        """Marca en error las importaciones que un reinicio dejó en `en_curso`.

        Sin esto, una importación interrumpida bloquearía toda importación futura con el
        índice único. Devuelve cuántas se han cerrado.
        """

        cursor = self._conexion.cursor()
        try:
            cursor.execute(_ABANDONAR_IMPORTACIONES, {"minutos": minutos})
            return int(cursor.rowcount or 0)
        finally:
            cursor.close()

    def cerrar_importacion(
        self,
        import_id: UUID,
        *,
        altas: int,
        actualizaciones: int,
        conservados_por_edicion: int,
        duracion_ms: int,
        estado: str,
        paginas: int = 0,
        descartes: int = 0,
        lapidas: int = 0,
    ) -> None:
        """Cierra el informe de la importación con sus contadores (§4.2 paso 6)."""

        self._ejecutar(
            _CERRAR_IMPORTACION,
            {
                "id": import_id,
                "paginas": paginas,
                "altas": altas,
                "actualizaciones": actualizaciones,
                "conservados": conservados_por_edicion,
                "descartes": descartes,
                "lapidas": lapidas,
                "duracion_ms": duracion_ms,
                "estado": estado,
            },
        )

    def finalizar_importacion(self, import_id: UUID, *, conservados_xml: int) -> None:
        """Da por terminada la pasada una vez escrito BaseX (§4.2.2 paso 6)."""

        self._ejecutar(_FINALIZAR_IMPORTACION, {"id": import_id, "xml": conservados_xml})

    def importaciones(self, *, limite: int, desde: int) -> list[InformeImportacion]:
        """Informes de la más reciente a la más antigua."""

        return [a_informe(f) for f in self._filas(_LISTAR_IMPORTACIONES, [limite, desde])]

    def contar_importaciones(self) -> int:
        """Total de importaciones registradas."""

        fila = self._fila(_CONTAR_IMPORTACIONES)
        return 0 if fila is None else int(fila["total"])

    def marcar_error(self, import_id: UUID, error: str = "INTERNAL_ERROR") -> None:
        """Deja en `error` el código estable de una importación que no se cerró (§3)."""

        self._ejecutar(_MARCAR_ERROR, {"id": import_id, "error": error})

    def importacion(self, import_id: UUID) -> InformeImportacion | None:
        """Informe de la importación, o None si el id no existe."""

        fila = self._fila(_IMPORTACION, [import_id])
        return None if fila is None else a_informe(fila)

    # -- auxiliares ---------------------------------------------------------

    def _ejecutar(
        self,
        consulta: str,
        parametros: Parametros = None,
    ) -> None:
        """Sentencia sin resultado: DELETE, INSERT de traza o UPDATE de contadores."""

        cursor = self._conexion.cursor()
        try:
            cursor.execute(consulta, parametros)
        except psycopg.errors.IntegrityError as exc:
            raise DBIntegrityError() from exc
        finally:
            cursor.close()

    def _parametros(
        self,
        ficha: FichaFuente,
        *,
        editados: Sequence[str],
        import_id: UUID | None,
    ) -> dict[str, Any]:
        """Ficha de la fuente → parámetros de la sentencia, con los compuestos aplanados."""

        varita = ficha.varita
        ubicacion = ficha.ubicacion
        return {
            "potterdb_id": ficha.potterdb_id,
            "slug": ficha.slug,
            "nombre": ficha.nombre,
            "nombre_original": ficha.nombre_original,
            "especie": ficha.especie,
            "genero": ficha.genero,
            "casa": ficha.casa,
            "rol": ficha.rol,
            "patronus": ficha.patronus,
            "vivo": ficha.vivo,
            "alias": ficha.alias,
            "varita_madera": varita.madera if varita else None,
            "varita_nucleo": varita.nucleo if varita else None,
            "varita_longitud": varita.longitud_cm if varita else None,
            "varitas": ficha.varitas,
            "latitud": ubicacion.latitud if ubicacion else None,
            "longitud": ubicacion.longitud if ubicacion else None,
            "nombre_lugar": ubicacion.nombre_lugar if ubicacion else None,
            "retrato_ref": ficha.retrato_ref,
            "video_ref": ficha.video_ref,
            "video_duracion_s": ficha.video_duracion_s,
            "import_id": import_id,
            "row_hash": ficha.row_hash,
            "editados": list(editados),
        }

    def _filas(
        self,
        consulta: str,
        parametros: Parametros = None,
    ) -> list[Mapping[str, Any]]:
        """Consulta que devuelve filas; una violación de integridad se traduce a 409."""

        cursor = self._conexion.cursor()
        try:
            cursor.execute(consulta, parametros)
            resultado = cursor.fetchall()
        except psycopg.errors.IntegrityError as exc:
            raise DBIntegrityError() from exc
        finally:
            cursor.close()
        if not isinstance(resultado, list):
            return []
        return [fila for fila in resultado if isinstance(fila, Mapping)]

    def _fila(
        self,
        consulta: str,
        parametros: Parametros = None,
    ) -> Mapping[str, Any] | None:
        """Consulta de una sola fila; `None` si no hay resultado."""

        cursor = self._conexion.cursor()
        try:
            cursor.execute(consulta, parametros)
            resultado = cursor.fetchone()
        except psycopg.errors.IntegrityError as exc:
            raise DBIntegrityError() from exc
        finally:
            cursor.close()
        return resultado if isinstance(resultado, Mapping) else None
