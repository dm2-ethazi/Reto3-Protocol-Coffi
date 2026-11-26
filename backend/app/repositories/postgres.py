"""Repositorio de PostgreSQL con SQL explícito (issue #6).

Cubre el contrato §4.2 (emparejamiento por `potterdb_id` e importación idempotente),
§4.2.2 (marca por campo en `campos_editados`) y §5.2 (consultas objeto-relacionales
Q1–Q5). No hay ORM: cada sentencia está escrita a mano y parametrizada.

Transacciones: el repositorio no confirma ni revierte. Quien lo usa abre la conexión y
decide cuándo hacer `commit`, de forma que el valor editado y su marca entran en la
misma transacción, como exige §4.2.2.
"""

import json
from collections.abc import Mapping, Sequence
from typing import Any, Final
from uuid import UUID

import psycopg

from app.core.errors import CharacterNotFoundError, DBIntegrityError
from app.models.personaje import (
    CampoEditado,
    Casa,
    FichaFuente,
    LugarPersonaje,
    Personaje,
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
    "alias",
)

_COLUMNAS: Final[str] = (
    "p.id, p.slug, p.potterdb_id, p.nombre, p.nombre_original, p.especie, p.genero,"
    " p.casa, p.rol, p.descripcion, p.patronus, p.vivo, p.alias,"
    " (p.varita).madera AS varita_madera,"
    " (p.varita).nucleo AS varita_nucleo,"
    " (p.varita).longitud_cm AS varita_longitud_cm,"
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

_ADOPTAR = (
    "UPDATE personaje AS p"
    " SET potterdb_id = %(potterdb_id)s"
    " WHERE p.id = %(id)s AND p.potterdb_id IS NULL"
    " RETURNING p.id"
)

_UPSERT = (
    "INSERT INTO personaje AS p ("
    " potterdb_id, slug, nombre, nombre_original, especie, genero, casa, rol, descripcion,"
    " patronus, vivo, alias, varita, ubicacion, retrato_ref, video_ref, video_duracion_s,"
    " import_id, row_hash)"
    " VALUES ("
    " %(potterdb_id)s, %(slug)s, %(nombre)s, %(nombre_original)s, %(especie)s,"
    " %(genero)s, %(casa)s, %(rol)s, %(descripcion)s, %(patronus)s, %(vivo)s,"
    " %(alias)s::text[],"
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
    " alias = CASE WHEN 'alias' = ANY(%(editados)s::text[])"
    "              THEN p.alias ELSE EXCLUDED.alias END,"
    " vivo = COALESCE(EXCLUDED.vivo, p.vivo),"
    " rol = COALESCE(EXCLUDED.rol, p.rol),"
    " descripcion = COALESCE(EXCLUDED.descripcion, p.descripcion),"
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

_LISTAR_BASE: Final[str] = f"SELECT {_COLUMNAS} FROM personaje p WHERE p.borrado_en IS NULL"

_DETALLE: Final[str] = (
    f"SELECT {_COLUMNAS} FROM personaje p WHERE p.slug = %s AND p.borrado_en IS NULL"
)

_CASAS: Final[str] = (
    "SELECT c.nombre, count(p.id) AS personajes"
    " FROM casa c"
    " LEFT JOIN personaje p ON p.casa = c.nombre AND p.borrado_en IS NULL"
    " GROUP BY c.nombre"
    " ORDER BY c.nombre"
)

_MEDIOS: Final[str] = f"SELECT {_COLUMNAS_MEDIO} FROM medio m WHERE m.slug = %s ORDER BY m.tipo"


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
    madera = fila.get("varita_madera")
    nucleo = fila.get("varita_nucleo")
    longitud = _numero(fila.get("varita_longitud_cm"))
    if madera is None and nucleo is None and longitud is None:
        return None
    return Varita(madera=madera, nucleo=nucleo, longitud_cm=longitud)


def _ubicacion(fila: Mapping[str, Any]) -> Ubicacion | None:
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


def _campos_editados(fila: Mapping[str, Any] | None) -> tuple[str, ...]:
    if fila is None:
        return ()
    return tuple(marca.campo for marca in _marcas(fila.get("campos_editados")))


class RepositorioPostgres:
    """Acceso a PostgreSQL 16 con SQL explícito y tipos compuestos."""

    def __init__(self, conexion: Conexion) -> None:
        self._conexion = conexion

    # -- lectura ------------------------------------------------------------

    def listar(
        self,
        *,
        casa: str | None = None,
        rol: str | None = None,
        q: str | None = None,
        limite: int = 20,
        desde: int = 0,
    ) -> list[Personaje]:
        """Listado con los filtros de §4.3; nunca devuelve filas con borrado_en."""

        condiciones: list[str] = []
        parametros: list[Any] = []
        if casa is not None:
            condiciones.append("p.casa = %s")
            parametros.append(casa)
        if rol is not None:
            condiciones.append("p.rol = %s")
            parametros.append(rol)
        if q is not None:
            condiciones.append("(p.nombre ILIKE %s OR p.slug ILIKE %s)")
            patron = f"%{q}%"
            parametros.extend((patron, patron))

        consulta = _LISTAR_BASE
        if condiciones:
            consulta = f"{consulta} AND {' AND '.join(condiciones)}"
        consulta = f"{consulta} ORDER BY p.nombre LIMIT %s OFFSET %s"
        parametros.extend((limite, desde))
        return [a_personaje(fila) for fila in self._filas(consulta, parametros)]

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

        asignaciones: list[str] = []
        parametros: dict[str, Any] = {"slug": slug}
        nuevos: list[str] = []
        for campo in CAMPOS_FUENTE:
            if campo not in enviados:
                continue
            valor = enviados[campo]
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
            nuevos.append(campo)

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

    def upsert(
        self,
        ficha: FichaFuente,
        *,
        import_id: UUID | None = None,
    ) -> ResultadoUpsert:
        """Importa una ficha: empareja por potterdb_id, adopta por slug y no resucita."""

        actual = self._fila(
            _BUSCAR,
            {"potterdb_id": ficha.potterdb_id, "slug": ficha.slug},
        )

        if actual is not None and actual["borrado_en"] is not None:
            return ResultadoUpsert(
                accion="descartado",
                id=int(actual["id"]),
                slug=str(actual["slug"]),
                potterdb_id=actual.get("potterdb_id"),
                slug_fuente=ficha.slug,
                slug_cambia=str(actual["slug"]) != ficha.slug,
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
                slug_fuente=ficha.slug,
                slug_cambia=str(actual["slug"]) != ficha.slug,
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
            slug_fuente=ficha.slug,
            slug_cambia=personaje.slug != ficha.slug,
            campos_conservados=conservados,
        )

    # -- auxiliares ---------------------------------------------------------

    def _parametros(
        self,
        ficha: FichaFuente,
        *,
        editados: Sequence[str],
        import_id: UUID | None,
    ) -> dict[str, Any]:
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
            "descripcion": ficha.descripcion,
            "patronus": ficha.patronus,
            "vivo": ficha.vivo,
            "alias": ficha.alias,
            "varita_madera": varita.madera if varita else None,
            "varita_nucleo": varita.nucleo if varita else None,
            "varita_longitud": varita.longitud_cm if varita else None,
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
        cursor = self._conexion.cursor()
        try:
            cursor.execute(consulta, parametros)
            resultado = cursor.fetchone()
        except psycopg.errors.IntegrityError as exc:
            raise DBIntegrityError() from exc
        finally:
            cursor.close()
        return resultado if isinstance(resultado, Mapping) else None
