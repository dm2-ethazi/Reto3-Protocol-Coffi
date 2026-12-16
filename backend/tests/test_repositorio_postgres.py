import json
import os
from collections.abc import Iterator, Mapping, Sequence
from datetime import UTC, datetime
from decimal import Decimal
from pathlib import Path
from typing import Any
from uuid import UUID

import psycopg
import pytest
from psycopg.rows import dict_row

from app.core.errors import CharacterNotFoundError, DBIntegrityError, SlugAlreadyExistsError
from app.models.personaje import (
    FichaFuente,
    PersonajeNuevo,
    PersonajePatch,
    Ubicacion,
    Varita,
)
from app.repositories.postgres import RepositorioPostgres, a_personaje

RAIZ = Path(__file__).resolve().parents[2]
SQL_DIR = RAIZ / "sql"


class CursorFalso:
    """Cursor con respuestas preparadas que recuerda lo que se le pidió."""

    def __init__(
        self,
        filas: Sequence[Mapping[str, Any]] | None = None,
        error: Exception | None = None,
    ) -> None:
        self.filas = list(filas or [])
        self.error = error
        self.consultas: list[tuple[str, Any]] = []
        self.cerrado = False

    def execute(self, consulta: str, parametros: Any = None) -> None:
        self.consultas.append((consulta, parametros))
        if self.error is not None:
            raise self.error

    def fetchone(self) -> Any:
        return self.filas[0] if self.filas else None

    def fetchall(self) -> Any:
        return list(self.filas)

    def close(self) -> None:
        self.cerrado = True


class ConexionFalsa:
    """Conexión que entrega un cursor por llamada, en el orden preparado."""

    def __init__(self, *respuestas: tuple[Sequence[Mapping[str, Any]], Exception | None]) -> None:
        self._respuestas = list(respuestas)
        self.cursores: list[CursorFalso] = []

    def cursor(self) -> CursorFalso:
        filas, error = self._respuestas.pop(0) if self._respuestas else ([], None)
        cursor = CursorFalso(filas, error)
        self.cursores.append(cursor)
        return cursor

    def commit(self) -> None:
        return None

    def rollback(self) -> None:
        return None


def fila(**cambios: Any) -> dict[str, Any]:
    """Fila completa de `personaje` tal y como la devuelve el repositorio."""

    base: dict[str, Any] = {
        "id": 1,
        "slug": "harry-potter",
        "potterdb_id": "3f1c0f9e-0000-4000-8000-000000000001",
        "nombre": "Harry Potter",
        "nombre_original": "Harry Potter",
        "especie": "human",
        "genero": "male",
        "casa": "Gryffindor",
        "rol": "Estudiante",
        "descripcion": "El niño que vivió",
        "patronus": "ciervo",
        "vivo": True,
        "alias": ["The Boy Who Lived"],
        "varita_madera": "Holly",
        "varita_nucleo": "Phoenix feather",
        "varita_longitud_cm": Decimal("27.9"),
        "latitud": Decimal("42.846718"),
        "longitud": Decimal("-2.671635"),
        "nombre_lugar": "Vitoria-Gasteiz",
        "retrato_ref": "media/retratos/harry-potter.jpg",
        "video_ref": None,
        "video_duracion_s": None,
        "import_id": UUID("00000000-0000-4000-8000-000000000001"),
        "actualizado_en": datetime(2026, 11, 26, 9, 0, tzinfo=UTC),
        "row_hash": "a" * 64,
        "borrado_en": None,
        "campos_editados": [{"campo": "rol", "autor": "desktop"}],
    }
    base.update(cambios)
    return base


def ficha(**cambios: Any) -> FichaFuente:
    base: dict[str, Any] = {
        "potterdb_id": "3f1c0f9e-0000-4000-8000-000000000001",
        "slug": "harry-potter",
        "nombre": "Harry Potter",
        "row_hash": "b" * 64,
        "especie": "human",
        "genero": "male",
        "casa": "Gryffindor",
        "alias": ["The Boy Who Lived"],
        "varita": Varita(madera="Holly", nucleo="Phoenix feather", longitud_cm=27.9),
        "ubicacion": Ubicacion(
            latitud=42.846718, longitud=-2.671635, nombre_lugar="Vitoria-Gasteiz"
        ),
        "patronus": "ciervo",
    }
    base.update(cambios)
    return FichaFuente(**base)


# --------------------------------------------------------------------------- #
# Modelo
# --------------------------------------------------------------------------- #


def test_a_personaje_descompone_compuestos_y_marcas() -> None:
    personaje = a_personaje(fila())

    assert personaje.slug == "harry-potter"
    assert personaje.varita == Varita(
        madera="Holly",
        nucleo="Phoenix feather",
        longitud_cm=27.9,
    )
    assert personaje.ubicacion == Ubicacion(
        latitud=42.846718,
        longitud=-2.671635,
        nombre_lugar="Vitoria-Gasteiz",
    )
    assert [marca.campo for marca in personaje.campos_editados] == ["rol"]
    assert personaje.campos_editados[0].autor == "desktop"
    assert personaje.alias == ["The Boy Who Lived"]


def test_a_personaje_sin_compuestos_ni_marcas() -> None:
    personaje = a_personaje(
        fila(
            varita_madera=None,
            varita_nucleo=None,
            varita_longitud_cm=None,
            latitud=None,
            longitud=None,
            nombre_lugar=None,
            alias=None,
            campos_editados=["nombre", {"campo": "casa"}],
        )
    )

    assert personaje.varita is None
    assert personaje.ubicacion is None
    assert personaje.alias == []
    assert [marca.campo for marca in personaje.campos_editados] == ["nombre", "casa"]


def test_a_personaje_ignora_campos_editados_que_no_son_lista() -> None:
    personaje = a_personaje(fila(campos_editados={"campo": "nombre"}))

    assert personaje.campos_editados == []


# --------------------------------------------------------------------------- #
# Lectura
# --------------------------------------------------------------------------- #


def test_listar_sin_filtros_pagina() -> None:
    conexion = ConexionFalsa(([fila()], None))

    resultado = RepositorioPostgres(conexion).listar()

    consulta, parametros = conexion.cursores[0].consultas[0]
    assert "p.borrado_en IS NULL" in consulta
    assert "f_nombre_propio(p.nombre)" in consulta
    assert "LIMIT %(limite)s OFFSET %(desde)s" in consulta
    assert parametros == {"limite": 20, "desde": 0}
    assert [personaje.slug for personaje in resultado] == ["harry-potter"]
    assert conexion.cursores[0].cerrado


def test_listar_con_casa_rol_y_busqueda() -> None:
    conexion = ConexionFalsa(([{"canonico": "harr"}], None), ([], None))

    RepositorioPostgres(conexion).listar(casa="Gryffindor", rol="Estudiante", q="harr", desde=40)

    consulta, parametros = conexion.cursores[1].consultas[0]
    assert "p.casa = %(casa)s" in consulta
    assert "lower(p.rol) = ANY(%(rol)s)" in consulta
    assert "f_nombre_propio(p.nombre)" in consulta
    assert "f_busqueda_nombre(p.nombre) LIKE" in consulta
    assert "f_busqueda_alias(p.alias) LIKE" in consulta
    assert "p.nombre ILIKE" not in consulta and "p.slug ILIKE" not in consulta
    assert "ORDER BY CASE WHEN f_busqueda_nombre(p.nombre) = %(exacto)s" in consulta
    assert parametros == {
        "casa": "Gryffindor",
        "rol": [
            "alumna",
            "alumnado",
            "alumnas",
            "alumno",
            "alumnos",
            "estudiante",
            "estudiantes",
            "student",
            "students",
        ],
        "termino_0": "% harr%",
        "exacto": " harr ",
        "prefijo": " harr%",
        "palabra": "% harr%",
        "limite": 20,
        "desde": 40,
    }


def test_busqueda_coincide_por_palabra_no_por_trozo() -> None:
    conexion = ConexionFalsa(([{"canonico": "harry"}], None), ([], None))

    RepositorioPostgres(conexion).listar(q="harry")

    consulta, parametros = conexion.cursores[1].consultas[0]
    # El espacio delante del término es lo que impide «Charybdis» o «Harry» dentro
    # de otra palabra: solo casa al principio de una palabra.
    assert "% harry%" not in consulta
    assert parametros["termino_0"] == "% harry%"


def test_busqueda_ignora_tildes_y_mayusculas() -> None:
    conexion = ConexionFalsa(([{"canonico": "hermione"}], None), ([], None))

    RepositorioPostgres(conexion).listar(q="HERMÍONE")

    # La forma canónica la pide el repositorio a PostgreSQL con f_busqueda(), la misma
    # función que normaliza el nombre y el alias: una sola regla, no dos.
    assert conexion.cursores[0].consultas[0][1] == {"q": "HERMÍONE"}
    consulta, parametros = conexion.cursores[1].consultas[0]
    assert "f_busqueda_nombre(p.nombre)" in consulta
    assert parametros["termino_0"] == "% hermione%"


def test_busqueda_no_interpreta_comodines_ni_comillas() -> None:
    conexion = ConexionFalsa(([{"canonico": "100 d arte"}], None), ([], None))

    RepositorioPostgres(conexion).listar(q="100%_d'arte")

    _, parametros = conexion.cursores[1].consultas[0]
    # f_busqueda() convierte los signos en separadores antes de comparar: `%`, `_` y
    # las comillas de la consulta no llegan a la base como comodines de LIKE.
    assert [parametros["termino_0"], parametros["termino_1"], parametros["termino_2"]] == [
        "% 100%",
        "% d%",
        "% arte%",
    ]


def test_busqueda_con_varios_terminos_exige_todos() -> None:
    conexion = ConexionFalsa(([{"canonico": "harry potter"}], None), ([], None))

    RepositorioPostgres(conexion).listar(q="harry potter")

    consulta, parametros = conexion.cursores[1].consultas[0]
    # Dos términos en el WHERE (con su alias) y dos comprobaciones de prefijo al ordenar.
    assert consulta.count("f_busqueda_nombre(p.nombre) LIKE %(") == 4
    assert parametros["termino_0"] == "% harry%"
    assert parametros["termino_1"] == "% potter%"
    assert parametros["exacto"] == " harry potter "
    assert parametros["prefijo"] == " harry%"


def test_busqueda_sin_letras_no_devuelve_todo() -> None:
    conexion = ConexionFalsa(([{"canonico": ""}], None), ([], None))

    RepositorioPostgres(conexion).listar(q="%%''--")

    consulta, parametros = conexion.cursores[1].consultas[0]
    assert consulta.endswith("ORDER BY p.nombre, p.id LIMIT %(limite)s OFFSET %(desde)s")
    # Sin palabras canónicas no hay nada que buscar: FALSE, nunca toda la tabla.
    assert "FALSE" in consulta
    assert parametros == {"limite": 20, "desde": 0}


def test_detalle_no_encontrado() -> None:
    conexion = ConexionFalsa(([], None))

    with pytest.raises(CharacterNotFoundError) as error:
        RepositorioPostgres(conexion).detalle("nadie")

    assert "nadie" in str(error.value)


def test_casas_cuenta_personajes_vivos() -> None:
    conexion = ConexionFalsa(([{"nombre": "Gryffindor", "personajes": 3}], None))

    casas = RepositorioPostgres(conexion).casas()

    assert casas[0].nombre == "Gryffindor"
    assert casas[0].personajes == 3
    assert "f_nombre_propio(p.nombre)" in conexion.cursores[0].consultas[0][0]


def test_medios_exige_personaje_existente() -> None:
    conexion = ConexionFalsa(
        ([fila()], None),
        ([{"id": 1, "slug": "harry-potter", "tipo": "retrato"}], None),
    )

    medios = RepositorioPostgres(conexion).medios("harry-potter")

    assert medios == [{"id": 1, "slug": "harry-potter", "tipo": "retrato"}]
    assert "FROM medio m" in conexion.cursores[1].consultas[0][0]


def test_por_lugar_q1() -> None:
    conexion = ConexionFalsa(
        (
            [
                {
                    "nombre": "Harry Potter",
                    "lugar": "Vitoria-Gasteiz",
                    "latitud_redondeada": Decimal("42.8467"),
                }
            ],
            None,
        )
    )

    filas = RepositorioPostgres(conexion).por_lugar("Vitoria-Gasteiz")

    consulta, parametros = conexion.cursores[0].consultas[0]
    assert "(p.ubicacion).nombre_lugar = %s" in consulta
    assert parametros == ["Vitoria-Gasteiz"]
    assert filas[0].latitud_redondeada == 42.8467


def test_por_alias_q2() -> None:
    conexion = ConexionFalsa(([fila()], None))

    resultado = RepositorioPostgres(conexion).por_alias("The Boy Who Lived")

    consulta, parametros = conexion.cursores[0].consultas[0]
    assert "p.alias @> ARRAY[%s]::text[]" in consulta
    assert parametros == ["The Boy Who Lived"]
    assert resultado[0].nombre == "Harry Potter"


def test_por_ubicacion_q3() -> None:
    conexion = ConexionFalsa(([fila()], None))

    RepositorioPostgres(conexion).por_ubicacion(
        Ubicacion(latitud=42.846718, longitud=-2.671635, nombre_lugar="Vitoria-Gasteiz")
    )

    consulta, parametros = conexion.cursores[0].consultas[0]
    assert "ROW(%s::numeric, %s::numeric, %s::varchar)::tipo_ubicacion" in consulta
    assert parametros == [42.846718, -2.671635, "Vitoria-Gasteiz"]


# --------------------------------------------------------------------------- #
# Escritura: ubicación (Q4 y Q5)
# --------------------------------------------------------------------------- #


def test_actualizar_ubicacion_q4() -> None:
    conexion = ConexionFalsa(([fila(nombre_lugar="Madrid")], None))

    personaje = RepositorioPostgres(conexion).actualizar_ubicacion(
        "harry-potter",
        Ubicacion(latitud=40.416775, longitud=-3.70379, nombre_lugar="Madrid"),
    )

    consulta, parametros = conexion.cursores[0].consultas[0]
    assert "(p.ubicacion).nombre_lugar" not in consulta.split("WHERE")[0]
    assert parametros == {
        "slug": "harry-potter",
        "latitud": 40.416775,
        "longitud": -3.70379,
        "nombre_lugar": "Madrid",
    }
    assert personaje.ubicacion is not None
    assert personaje.ubicacion.nombre_lugar == "Madrid"


def test_actualizar_ubicacion_sin_personaje() -> None:
    conexion = ConexionFalsa(([], None))

    with pytest.raises(CharacterNotFoundError):
        RepositorioPostgres(conexion).actualizar_ubicacion(
            "nadie",
            Ubicacion(latitud=0, longitud=0, nombre_lugar="X"),
        )


def test_renombrar_lugar_q5() -> None:
    conexion = ConexionFalsa(([fila(nombre_lugar="Bilbao")], None))

    RepositorioPostgres(conexion).renombrar_lugar("harry-potter", "Bilbao")

    consulta, parametros = conexion.cursores[0].consultas[0]
    assert "(p.ubicacion).latitud" in consulta
    assert "AND p.ubicacion IS NOT NULL" in consulta
    assert parametros == {"slug": "harry-potter", "nombre_lugar": "Bilbao"}


def test_renombrar_lugar_sin_ubicacion() -> None:
    conexion = ConexionFalsa(([], None))

    with pytest.raises(CharacterNotFoundError) as error:
        RepositorioPostgres(conexion).renombrar_lugar("luna-lovegood", "Bilbao")

    assert "luna-lovegood" in str(error.value)


# --------------------------------------------------------------------------- #
# Escritura: PATCH con marca por campo (§4.2.2)
# --------------------------------------------------------------------------- #


def test_parchear_marca_el_campo_y_conserva_las_marcas_anteriores() -> None:
    conexion = ConexionFalsa(
        ([fila()], None),
        (
            [
                fila(nombre="Harry J. Potter"),
            ],
            None,
        ),
    )

    RepositorioPostgres(conexion).parchear(
        "harry-potter",
        PersonajePatch(nombre="Harry J. Potter"),
        autor="desktop",
    )

    consulta, parametros = conexion.cursores[1].consultas[0]
    assert "SET nombre = %(nombre)s" in consulta
    assert "campos_editados = %(campos_editados)s::jsonb" in consulta
    assert parametros["nombre"] == "Harry J. Potter"
    assert json.loads(parametros["campos_editados"]) == [
        {"campo": "rol", "autor": "desktop"},
        {"campo": "nombre", "autor": "desktop"},
    ]


def test_parchear_no_duplica_la_marca_del_mismo_campo() -> None:
    conexion = ConexionFalsa(
        ([fila(campos_editados=[{"campo": "nombre", "autor": "android"}])], None),
        ([fila()], None),
    )

    RepositorioPostgres(conexion).parchear(
        "harry-potter",
        PersonajePatch(nombre="Harry Potter"),
        autor="desktop",
    )

    _, parametros = conexion.cursores[1].consultas[0]
    assert json.loads(parametros["campos_editados"]) == [
        {"campo": "nombre", "autor": "desktop"},
    ]


def test_parchear_varita_alias_y_nulos() -> None:
    conexion = ConexionFalsa(([fila()], None), ([fila()], None))

    RepositorioPostgres(conexion).parchear(
        "harry-potter",
        PersonajePatch(
            varita=Varita(madera="Vine", nucleo="Dragon heartstring", longitud_cm=27.3),
            alias=["Harry", "The Boy Who Lived"],
        ),
    )

    consulta, parametros = conexion.cursores[1].consultas[0]
    assert "ROW(%(varita_madera)s::varchar" in consulta
    assert "alias = %(alias)s::text[]" in consulta
    assert parametros["varita_madera"] == "Vine"
    assert parametros["varita_longitud"] == 27.3
    assert parametros["alias"] == ["Harry", "The Boy Who Lived"]
    assert json.loads(parametros["campos_editados"]) == [
        {"campo": "rol", "autor": "desktop"},
        {"campo": "varita"},
        {"campo": "alias"},
    ]


def test_parchear_varita_nula() -> None:
    conexion = ConexionFalsa(([fila()], None), ([fila(varita_madera=None)], None))

    RepositorioPostgres(conexion).parchear("harry-potter", PersonajePatch(varita=None))

    _, parametros = conexion.cursores[1].consultas[0]
    assert parametros["varita_madera"] is None
    assert parametros["varita_nucleo"] is None
    assert parametros["varita_longitud"] is None


def test_parchear_sin_campos_no_escribe() -> None:
    conexion = ConexionFalsa(([fila()], None))

    # La API rechaza un PATCH vacío; el repositorio, si llegara, tampoco debe escribir.
    personaje = RepositorioPostgres(conexion).parchear(
        "harry-potter", PersonajePatch.model_construct()
    )

    assert personaje.nombre == "Harry Potter"
    assert len(conexion.cursores) == 1


def test_parchear_personaje_borrado() -> None:
    conexion = ConexionFalsa(([], None))

    with pytest.raises(CharacterNotFoundError):
        RepositorioPostgres(conexion).parchear("harry-potter", PersonajePatch(nombre="X"))


# --------------------------------------------------------------------------- #
# Listado con total, alta y lápida (#7)
# --------------------------------------------------------------------------- #


def test_contar_comparte_los_filtros_del_listado() -> None:
    conexion = ConexionFalsa(([{"canonico": "harr"}], None), ([{"total": 7}], None))

    total = RepositorioPostgres(conexion).contar(casa="Gryffindor", q="harr")

    consulta, parametros = conexion.cursores[1].consultas[0]
    assert "count(*) AS total" in consulta
    assert "p.borrado_en IS NULL" in consulta
    assert "f_nombre_propio(p.nombre)" in consulta
    assert parametros == {"casa": "Gryffindor", "termino_0": "% harr%"}
    assert total == 7


def test_contar_sin_filas_devuelve_cero() -> None:
    conexion = ConexionFalsa(([], None))

    assert RepositorioPostgres(conexion).contar() == 0


def test_listar_con_orden_descendente_y_desempate_por_id() -> None:
    conexion = ConexionFalsa(([], None))

    RepositorioPostgres(conexion).listar(orden="-actualizado_en")

    consulta, _ = conexion.cursores[0].consultas[0]
    assert "ORDER BY p.actualizado_en DESC, p.id" in consulta


def test_listar_ignora_un_orden_desconocido() -> None:
    conexion = ConexionFalsa(([], None))

    RepositorioPostgres(conexion).listar(orden="; DROP TABLE personaje")

    consulta, _ = conexion.cursores[0].consultas[0]
    assert "ORDER BY p.nombre, p.id" in consulta


def test_crear_marca_los_campos_de_fuente_enviados() -> None:
    conexion = ConexionFalsa(([fila()], None))

    creado = RepositorioPostgres(conexion).crear(
        PersonajeNuevo(slug="harry-potter", nombre="Harry Potter", casa="Gryffindor"),
        autor="desktop",
    )

    consulta, parametros = conexion.cursores[0].consultas[0]
    assert "INSERT INTO personaje" in consulta
    assert "ON CONFLICT (slug) DO NOTHING" in consulta
    assert parametros["slug"] == "harry-potter"
    assert parametros["varita_madera"] is None
    assert len(parametros["row_hash"]) == 64
    assert json.loads(parametros["campos_editados"]) == [
        {"campo": "nombre", "autor": "desktop"},
        {"campo": "casa", "autor": "desktop"},
    ]
    assert creado.slug == "harry-potter"


def test_crear_con_slug_existente() -> None:
    conexion = ConexionFalsa(([], None))

    with pytest.raises(SlugAlreadyExistsError) as error:
        RepositorioPostgres(conexion).crear(
            PersonajeNuevo(slug="harry-potter", nombre="Harry Potter")
        )

    assert "harry-potter" in str(error.value)


def test_borrar_escribe_la_lapida() -> None:
    conexion = ConexionFalsa(([fila(borrado_en=datetime(2026, 12, 1, tzinfo=UTC))], None))

    borrado = RepositorioPostgres(conexion).borrar("harry-potter")

    consulta, parametros = conexion.cursores[0].consultas[0]
    assert "SET borrado_en = now()" in consulta
    assert "AND p.borrado_en IS NULL" in consulta
    assert parametros == ["harry-potter"]
    assert borrado.borrado_en is not None


def test_borrar_personaje_inexistente() -> None:
    conexion = ConexionFalsa(([], None))

    with pytest.raises(CharacterNotFoundError):
        RepositorioPostgres(conexion).borrar("nadie")


def test_borrar_medios_del_personaje() -> None:
    conexion = ConexionFalsa(([], None))

    RepositorioPostgres(conexion).borrar_medios("harry-potter")

    consulta, parametros = conexion.cursores[0].consultas[0]
    assert consulta == "DELETE FROM medio WHERE slug = %s"
    assert parametros == ["harry-potter"]


# --------------------------------------------------------------------------- #
# Escritura: importación idempotente (§4.2)
# --------------------------------------------------------------------------- #


def test_upsert_alta() -> None:
    conexion = ConexionFalsa(([], None), ([fila()], None))

    resultado = RepositorioPostgres(conexion).upsert(
        ficha(),
        import_id=UUID("00000000-0000-4000-8000-000000000001"),
    )

    consulta, parametros = conexion.cursores[1].consultas[0]
    assert "ON CONFLICT (potterdb_id) DO UPDATE" in consulta
    assert "'nombre' = ANY(%(editados)s::text[])" in consulta
    assert "descripcion" not in parametros
    assert "descripcion" not in consulta.split("RETURNING")[0]
    assert parametros["editados"] == []
    assert resultado.accion == "alta"
    assert resultado.slug == "harry-potter"
    assert resultado.slug_cambia is False


def test_upsert_sin_cambios_no_escribe() -> None:
    conexion = ConexionFalsa(([fila(row_hash="b" * 64)], None))

    resultado = RepositorioPostgres(conexion).upsert(ficha())

    assert resultado.accion == "sin_cambios"
    assert len(conexion.cursores) == 1


def test_upsert_actualiza_y_conserva_los_campos_marcados() -> None:
    conexion = ConexionFalsa(
        (
            [
                fila(
                    row_hash="c" * 64,
                    campos_editados=[{"campo": "nombre", "autor": "desktop"}],
                )
            ],
            None,
        ),
        ([fila()], None),
    )

    resultado = RepositorioPostgres(conexion).upsert(ficha())

    _, parametros = conexion.cursores[1].consultas[0]
    assert parametros["editados"] == ["nombre"]
    assert resultado.accion == "actualizacion"
    assert resultado.campos_conservados == ["nombre"]


def test_upsert_adopta_la_fila_heredada_por_slug() -> None:
    conexion = ConexionFalsa(
        ([fila(potterdb_id=None, row_hash="c" * 64)], None),
        ([{"id": 1}], None),
        ([fila()], None),
    )

    resultado = RepositorioPostgres(conexion).upsert(ficha())

    consulta_adopcion, parametros_adopcion = conexion.cursores[1].consultas[0]
    assert "SET potterdb_id = %(potterdb_id)s" in consulta_adopcion
    assert "p.potterdb_id IS NULL" in consulta_adopcion
    assert parametros_adopcion == {
        "id": 1,
        "potterdb_id": "3f1c0f9e-0000-4000-8000-000000000001",
    }
    assert resultado.accion == "actualizacion"


def test_upsert_informa_del_slug_distinto_y_conserva_el_local() -> None:
    conexion = ConexionFalsa(
        ([fila(slug="harry-potter", row_hash="c" * 64)], None),
        ([fila(slug="harry-potter")], None),
    )

    resultado = RepositorioPostgres(conexion).upsert(ficha(slug="harry-james-potter"))

    consulta, _ = conexion.cursores[1].consultas[0]
    assert "slug =" not in consulta.split("ON CONFLICT")[1]
    assert resultado.slug == "harry-potter"
    assert resultado.slug_fuente == "harry-james-potter"
    assert resultado.slug_cambia is True


def test_upsert_no_resucita_un_personaje_borrado() -> None:
    conexion = ConexionFalsa(([fila(borrado_en=datetime(2026, 11, 20, tzinfo=UTC))], None))

    resultado = RepositorioPostgres(conexion).upsert(ficha())

    assert resultado.accion == "descartado"
    assert len(conexion.cursores) == 1


def test_upsert_sin_fila_devuelta() -> None:
    conexion = ConexionFalsa(([], None), ([], None))

    with pytest.raises(DBIntegrityError):
        RepositorioPostgres(conexion).upsert(ficha())


def test_integridad_se_traduce_a_db_integrity_error() -> None:
    conexion = ConexionFalsa(([], psycopg.errors.IntegrityError("check")))

    with pytest.raises(DBIntegrityError) as error:
        RepositorioPostgres(conexion).listar()

    assert error.value.code.value == "DB_INTEGRITY_ERROR"
    assert conexion.cursores[0].cerrado


# --------------------------------------------------------------------------- #
# Integración con PostgreSQL real (se salta sin POSTGRES_TEST_URL)
# --------------------------------------------------------------------------- #


@pytest.fixture(scope="session")
def dsn() -> str:
    valor = os.environ.get("POSTGRES_TEST_URL")
    if not valor:
        pytest.skip("Define POSTGRES_TEST_URL=postgresql://… para probar contra PostgreSQL")
    return valor


@pytest.fixture(scope="session")
def esquema(dsn: str) -> None:
    """Aplica 001–006 una vez; el DDL es idempotente."""

    with psycopg.connect(dsn, autocommit=True) as conexion:
        for ruta in sorted(SQL_DIR.glob("[0-9][0-9][0-9]_*.sql")):
            conexion.execute(ruta.read_text(encoding="utf-8"))


@pytest.fixture
def conexion(dsn: str, esquema: None) -> Iterator[psycopg.Connection[dict[str, Any]]]:
    conexion_real = psycopg.connect(dsn, row_factory=dict_row)
    try:
        yield conexion_real
    finally:
        conexion_real.rollback()
        conexion_real.close()


@pytest.fixture
def repo(conexion: psycopg.Connection[dict[str, Any]]) -> RepositorioPostgres:
    return RepositorioPostgres(conexion)


def test_integracion_alta_detalle_y_listado(repo: RepositorioPostgres) -> None:
    resultado = repo.upsert(ficha())

    assert resultado.accion == "alta"
    detalle = repo.detalle("harry-potter")
    assert detalle.potterdb_id == "3f1c0f9e-0000-4000-8000-000000000001"
    assert detalle.varita is not None
    assert detalle.varita.madera == "Holly"
    assert detalle.ubicacion is not None
    assert detalle.ubicacion.nombre_lugar == "Vitoria-Gasteiz"
    assert [p.slug for p in repo.listar(casa="Gryffindor")] == ["harry-potter"]
    gryffindor = repo.casas()[0]
    assert gryffindor.nombre == "Gryffindor"
    assert gryffindor.personajes == 1


def test_integracion_busqueda_por_nombre_y_alias(repo: RepositorioPostgres) -> None:
    repo.upsert(ficha(alias=["The Boy Who Lived"]))

    for texto in ("harry", "boy who"):
        assert [p.slug for p in repo.listar(q=texto)] == ["harry-potter"]
        assert repo.contar(q=texto) == 1


def test_integracion_segunda_pasada_no_actualiza(repo: RepositorioPostgres) -> None:
    repo.upsert(ficha())

    assert repo.upsert(ficha()).accion == "sin_cambios"


def test_integracion_patch_marca_y_la_importacion_respeta(
    repo: RepositorioPostgres,
) -> None:
    repo.upsert(ficha())
    repo.parchear("harry-potter", PersonajePatch(nombre="Harry J. Potter"), autor="desktop")

    cambiado = repo.upsert(ficha(nombre="Harry Potter", row_hash="d" * 64))

    assert cambiado.campos_conservados == ["nombre"]
    assert repo.detalle("harry-potter").nombre == "Harry J. Potter"


def test_integracion_adopcion_por_slug(
    repo: RepositorioPostgres,
    conexion: psycopg.Connection[dict[str, Any]],
) -> None:
    conexion.execute(
        "INSERT INTO personaje (slug, nombre, row_hash) VALUES (%s, %s, %s)",
        ["ronald-weasley", "Ronald Weasley", "e" * 64],
    )

    resultado = repo.upsert(
        ficha(
            potterdb_id="3f1c0f9e-0000-4000-8000-000000000002",
            slug="ronald-weasley",
            nombre="Ronald Weasley",
            row_hash="f" * 64,
        )
    )

    assert resultado.accion == "actualizacion"
    assert repo.detalle("ronald-weasley").potterdb_id == "3f1c0f9e-0000-4000-8000-000000000002"


def test_integracion_slug_de_la_fuente_distinto(
    repo: RepositorioPostgres,
    conexion: psycopg.Connection[dict[str, Any]],
) -> None:
    repo.upsert(ficha())
    conexion.execute("UPDATE personaje SET row_hash = %s", ["0" * 64])

    resultado = repo.upsert(ficha(slug="harry-james-potter", row_hash="1" * 64))

    assert resultado.slug_cambia is True
    assert resultado.slug == "harry-potter"
    assert repo.detalle("harry-potter").slug == "harry-potter"


def test_integracion_borrado_no_vuelve(
    repo: RepositorioPostgres,
    conexion: psycopg.Connection[dict[str, Any]],
) -> None:
    repo.upsert(ficha())
    conexion.execute("UPDATE personaje SET borrado_en = now() WHERE slug = %s", ["harry-potter"])

    assert repo.upsert(ficha(row_hash="2" * 64)).accion == "descartado"
    with pytest.raises(CharacterNotFoundError):
        repo.detalle("harry-potter")


def test_integracion_q1_a_q5(repo: RepositorioPostgres) -> None:
    repo.upsert(ficha())

    assert [f.nombre for f in repo.por_lugar("Vitoria-Gasteiz")] == ["Harry Potter"]
    assert [p.slug for p in repo.por_alias("The Boy Who Lived")] == ["harry-potter"]
    assert [
        p.slug
        for p in repo.por_ubicacion(
            Ubicacion(latitud=42.846718, longitud=-2.671635, nombre_lugar="Vitoria-Gasteiz")
        )
    ] == ["harry-potter"]

    movido = repo.actualizar_ubicacion(
        "harry-potter",
        Ubicacion(latitud=40.416775, longitud=-3.70379, nombre_lugar="Madrid"),
    )
    assert movido.ubicacion is not None
    assert movido.ubicacion.nombre_lugar == "Madrid"

    renombrado = repo.renombrar_lugar("harry-potter", "Bilbao")
    assert renombrado.ubicacion is not None
    assert renombrado.ubicacion.nombre_lugar == "Bilbao"
    assert renombrado.ubicacion.latitud == 40.416775


# --------------------------------------------------------------------------- #
# Importación de PotterDB (#8)
# --------------------------------------------------------------------------- #


def test_importacion_devuelve_el_informe_de_la_fila() -> None:
    import_id = UUID("00000000-0000-4000-8000-0000000000b1")
    conexion = ConexionFalsa(
        (
            [
                {
                    "id": import_id,
                    "iniciada_en": datetime(2026, 12, 1, 9, 0, tzinfo=UTC),
                    "terminada_en": datetime(2026, 12, 1, 9, 0, 4, tzinfo=UTC),
                    "paginas": 3,
                    "altas": 2,
                    "actualizaciones": 1,
                    "conservados_por_edicion": 2,
                    "descartes": 4,
                    "lapsus": 1,
                    "duracion_ms": 4200,
                    "estado": "ok",
                }
            ],
            None,
        )
    )

    informe = RepositorioPostgres(conexion).importacion(import_id)

    assert informe is not None
    assert informe.import_id == import_id
    assert (informe.paginas, informe.altas, informe.actualizaciones) == (3, 2, 1)
    assert (informe.descartes, informe.lapidas) == (4, 1)
    assert informe.estado == "ok"
    assert informe.duracion_ms == 4200
    assert conexion.cursores[0].consultas[0][1] == [import_id]


def test_importacion_desconocida_es_none() -> None:
    assert RepositorioPostgres(ConexionFalsa(([], None))).importacion(UUID(int=1)) is None


def test_marcar_error_cierra_la_importacion_en_curso() -> None:
    import_id = UUID("00000000-0000-4000-8000-0000000000b2")
    conexion = ConexionFalsa()

    RepositorioPostgres(conexion).marcar_error(import_id)

    consulta, parametros = conexion.cursores[0].consultas[0]
    assert "estado = 'error'" in consulta
    assert "estado = 'en_curso'" in consulta
    assert parametros == {"id": import_id, "error": "INTERNAL_ERROR"}


def test_marcar_error_guarda_el_codigo_estable() -> None:
    import_id = UUID("00000000-0000-4000-8000-0000000000b4")
    conexion = ConexionFalsa()

    RepositorioPostgres(conexion).marcar_error(import_id, "POTTERDB_UNAVAILABLE")

    _, parametros = conexion.cursores[0].consultas[0]
    assert parametros["error"] == "POTTERDB_UNAVAILABLE"


def test_cerrar_importacion_guarda_paginas_descartes_y_lapidas() -> None:
    import_id = UUID("00000000-0000-4000-8000-0000000000b3")
    conexion = ConexionFalsa()

    RepositorioPostgres(conexion).cerrar_importacion(
        import_id,
        paginas=7,
        altas=2,
        actualizaciones=1,
        conservados_por_edicion=2,
        descartes=3,
        lapidas=4,
        duracion_ms=900,
        estado="ok",
    )

    consulta, parametros = conexion.cursores[0].consultas[0]
    assert "paginas = %(paginas)s" in consulta
    assert "lapsus = %(lapidas)s" in consulta
    assert parametros["paginas"] == 7
    assert parametros["descartes"] == 3
    assert parametros["lapidas"] == 4


def test_filtro_rol_acepta_sinonimos_canonicos() -> None:
    conexion = ConexionFalsa(([{"total": 2}], None))

    total = RepositorioPostgres(conexion).contar(rol="Estudiante")

    consulta, parametros = conexion.cursores[0].consultas[0]
    assert "lower(p.rol) = ANY(%(rol)s)" in consulta
    assert "estudiante" in parametros["rol"]
    assert "alumnado" in parametros["rol"]
    assert total == 2


def test_upsert_reidentifica_la_fila_emparejada_por_slug() -> None:
    heredada = fila(potterdb_id="id-anterior")
    conexion = ConexionFalsa(
        ([heredada], None),
        ([{"id": 1}], None),
        ([fila(potterdb_id="id-nuevo")], None),
    )

    resultado = RepositorioPostgres(conexion).upsert(ficha(potterdb_id="id-nuevo"))

    consulta, parametros = conexion.cursores[1].consultas[0]
    assert "SET potterdb_id = %(potterdb_id)s" in consulta
    assert parametros == {"id": 1, "potterdb_id": "id-nuevo"}
    assert resultado.accion == "actualizacion"
    assert resultado.potterdb_id == "id-nuevo"
    assert resultado.slug == "harry-potter"
