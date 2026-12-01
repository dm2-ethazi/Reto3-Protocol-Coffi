"""Acceso a PostgreSQL que usa el CSV (#9), con un doble de conexión."""

from datetime import UTC, datetime
from decimal import Decimal
from uuid import UUID

import psycopg
import pytest

from app.core.errors import DBIntegrityError
from app.models.csv import FichaCsv
from app.repositories.postgres import RepositorioPostgres

IMPORT_ID = UUID("00000000-0000-4000-8000-000000000001")


class CursorFalso:
    """Cursor con lotes para `fetchmany` y filas para `fetchone`."""

    def __init__(
        self,
        filas: list[dict[str, object]] | None = None,
        lotes: list[list[dict[str, object]]] | None = None,
        error: Exception | None = None,
    ) -> None:
        self.filas = list(filas or [])
        self.lotes = list(lotes or [])
        self.error = error
        self.consultas: list[tuple[str, object]] = []
        self.cerrado = False

    def execute(self, consulta: str, parametros: object = None) -> None:
        self.consultas.append((consulta, parametros))
        if self.error is not None:
            raise self.error

    def fetchone(self) -> object:
        return self.filas[0] if self.filas else None

    def fetchall(self) -> object:
        return list(self.filas)

    def fetchmany(self, size: int = 1) -> object:
        return self.lotes.pop(0) if self.lotes else []

    def close(self) -> None:
        self.cerrado = True


class ConexionFalsa:
    def __init__(self, *cursores: CursorFalso) -> None:
        self._cursores = list(cursores)
        self.cursores: list[CursorFalso] = []

    def cursor(self) -> CursorFalso:
        cursor = self._cursores.pop(0) if self._cursores else CursorFalso()
        self.cursores.append(cursor)
        return cursor

    def commit(self) -> None:
        return None

    def rollback(self) -> None:
        return None


def fila(**cambios: object) -> dict[str, object]:
    """Fila completa de `personaje`, como la devuelve el repositorio."""

    base: dict[str, object] = {
        "id": 1,
        "slug": "harry-potter",
        "potterdb_id": "3f1c0f9e-0000-4000-8000-000000000001",
        "nombre": "Harry Potter",
        "nombre_original": None,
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
        "retrato_ref": None,
        "video_ref": None,
        "video_duracion_s": None,
        "import_id": IMPORT_ID,
        "actualizado_en": datetime(2026, 11, 26, 9, 0, tzinfo=UTC),
        "row_hash": "a" * 64,
        "borrado_en": None,
        "campos_editados": [{"campo": "rol", "autor": "desktop"}],
    }
    base.update(cambios)
    return base


def ficha(**cambios: object) -> FichaCsv:
    base: dict[str, object] = {
        "slug": "harry-potter",
        "nombre": "Harry Potter",
        "row_hash": "a" * 64,
        "alias": ["The Boy Who Lived"],
    }
    base.update(cambios)
    return FichaCsv(**base)


def test_recorrer_personajes_en_lotes() -> None:
    cursor = CursorFalso(lotes=[[fila()], []])

    personajes = list(RepositorioPostgres(ConexionFalsa(cursor)).personajes())

    consulta = cursor.consultas[0][0]
    assert "FROM personaje p" in consulta
    assert "ORDER BY p.id" in consulta
    assert [personaje.slug for personaje in personajes] == ["harry-potter"]
    assert cursor.cerrado


def test_buscar_para_csv_empareja_por_slug_y_potterdb_id() -> None:
    cursor = CursorFalso(filas=[fila()])

    encontrado = RepositorioPostgres(ConexionFalsa(cursor)).buscar_para_csv(
        "harry-potter", "3f1c0f9e-0000-4000-8000-000000000001"
    )

    consulta, parametros = cursor.consultas[0]
    assert "p.slug = %(slug)s" in consulta
    assert "p.potterdb_id = %(potterdb_id)s" in consulta
    assert parametros == {
        "slug": "harry-potter",
        "potterdb_id": "3f1c0f9e-0000-4000-8000-000000000001",
    }
    assert encontrado is not None
    assert encontrado.nombre == "Harry Potter"
    assert cursor.cerrado


def test_buscar_para_csv_sin_fila_es_un_alta() -> None:
    cursor = CursorFalso()

    assert RepositorioPostgres(ConexionFalsa(cursor)).buscar_para_csv("nadie") is None


def test_guardar_csv_escribe_las_22_columnas_con_el_import_id_del_servidor() -> None:
    cursor = CursorFalso(filas=[{"id": 1}])

    RepositorioPostgres(ConexionFalsa(cursor)).guardar_csv(ficha(), import_id=IMPORT_ID)

    consulta, parametros = cursor.consultas[0]
    assert "ON CONFLICT (slug) DO UPDATE" in consulta
    assert "campos_editados = EXCLUDED.campos_editados" in consulta
    assert parametros["import_id"] == IMPORT_ID
    assert parametros["alias"] == ["The Boy Who Lived"]
    assert parametros["campos_editados"] == "[]"
    assert parametros["varita_madera"] is None
    assert parametros["latitud"] is None


def test_guardar_csv_sin_fila_devuelta() -> None:
    with pytest.raises(DBIntegrityError):
        RepositorioPostgres(ConexionFalsa(CursorFalso())).guardar_csv(ficha(), import_id=IMPORT_ID)


def test_vaciar_e_importacion_registrada() -> None:
    conexion = ConexionFalsa()

    repo = RepositorioPostgres(conexion)
    repo.vaciar_personajes()
    repo.iniciar_importacion(IMPORT_ID)
    repo.cerrar_importacion(
        IMPORT_ID,
        altas=1,
        actualizaciones=2,
        conservados_por_edicion=1,
        duracion_ms=5,
        estado="ok",
    )

    consultas = [cursor.consultas[0][0] for cursor in conexion.cursores]
    assert consultas[0] == "DELETE FROM personaje"
    assert "INSERT INTO importacion" in consultas[1]
    assert "UPDATE importacion" in consultas[2]
    assert conexion.cursores[2].consultas[0][1]["altas"] == 1
    assert conexion.cursores[2].consultas[0][1]["estado"] == "ok"


def test_vaciar_con_fk_rota_se_traduce_a_db_integrity_error() -> None:
    cursor = CursorFalso(error=psycopg.errors.IntegrityError("fk"))

    with pytest.raises(DBIntegrityError):
        RepositorioPostgres(ConexionFalsa(cursor)).vaciar_personajes()

    assert cursor.cerrado
