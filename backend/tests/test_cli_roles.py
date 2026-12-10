"""Pruebas de la siembra de roles desde la evidencia de PotterDB (#roles)."""

import json
import os
from pathlib import Path

import psycopg
import pytest

from app.cli.roles import clasificar, roles_de_evidencia

RAIZ = Path(__file__).resolve().parents[2]
SQL_DIR = RAIZ / "sql"


def test_clasificar_profesorado_por_su_puesto() -> None:
    assert (
        clasificar(
            {
                "house": "Gryffindor",
                "jobs": ["Headmaster of Hogwarts School of Witchcraft and Wizardry"],
            }
        )
        == "profesorado"
    )
    assert clasificar({"house": None, "titles": ["Professor"]}) == "profesorado"


def test_clasificar_alumnado_por_su_casa() -> None:
    assert clasificar({"house": "Slytherin", "jobs": []}) == "alumnado"


def test_clasificar_resto_sin_casa_ni_plantilla() -> None:
    assert clasificar({"house": None, "jobs": ["Author"]}) == "resto"


def test_roles_de_evidencia_recorre_carpetas_y_gana_la_ultima(
    tmp_path: Path,
) -> None:
    carpeta = tmp_path / "import-1"
    carpeta.mkdir()
    (carpeta / "pagina-0001.json").write_text(
        json.dumps(
            {
                "data": [
                    {
                        "id": "abc",
                        "attributes": {"name": "Harry Potter", "house": "Gryffindor"},
                    },
                    {
                        "id": "def",
                        "attributes": {"name": "Sin casa", "house": None, "jobs": []},
                    },
                ]
            }
        ),
        encoding="utf-8",
    )
    (tmp_path / "indice.json").write_text("{}", encoding="utf-8")

    roles = roles_de_evidencia(tmp_path)

    assert roles == {"abc": "alumnado", "def": "resto"}


@pytest.fixture(scope="session")
def dsn() -> str:
    valor = os.environ.get("POSTGRES_TEST_URL")
    if not valor:
        pytest.skip("Define POSTGRES_TEST_URL=postgresql://… para probar contra PostgreSQL")
    return valor


def test_aplicar_solo_rellena_los_nulos(dsn: str) -> None:
    from app.cli.roles import aplicar

    with psycopg.connect(dsn, autocommit=True) as conexion:
        for ruta in sorted(SQL_DIR.glob("[0-9][0-9][0-9]_*.sql")):
            conexion.execute(ruta.read_text(encoding="utf-8"))
        conexion.execute("DELETE FROM personaje WHERE potterdb_id LIKE 'test-%'")
        conexion.execute(
            "INSERT INTO personaje (slug, nombre, rol, row_hash, potterdb_id)"
            " VALUES ('test-nulo', 'Nulo', NULL, %s, 'test-nulo'),"
            " ('test-editor', 'Editor', 'profesorado', %s, 'test-editor')",
            ["a" * 64, "b" * 64],
        )

    cambios = aplicar({"test-nulo": "alumnado", "test-editor": "alumnado"}, dsn)

    with psycopg.connect(dsn) as conexion:
        filas = dict(
            conexion.execute(
                "SELECT potterdb_id, rol FROM personaje WHERE potterdb_id LIKE 'test-%'"
            ).fetchall()
        )
    assert cambios == {"alumnado": 1, "profesorado": 0, "resto": 0}
    assert filas == {"test-nulo": "alumnado", "test-editor": "profesorado"}
