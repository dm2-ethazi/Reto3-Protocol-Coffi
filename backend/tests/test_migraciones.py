"""Las migraciones definen lo que el backend usa. Sin base de datos: corre en CI."""

import re
from pathlib import Path

BACKEND = Path(__file__).parents[1]
SQL = BACKEND.parent / "sql"


def test_las_funciones_que_usa_el_repositorio_tienen_migracion() -> None:
    codigo = (BACKEND / "app" / "repositories" / "postgres.py").read_text(encoding="utf-8")
    migraciones = "".join(p.read_text(encoding="utf-8") for p in SQL.glob("[0-9]*.sql"))

    usadas = set(re.findall(r"\b(f_\w+)\(", codigo))
    definidas = set(re.findall(r"CREATE OR REPLACE FUNCTION (f_\w+)", migraciones))

    assert usadas, "el repositorio debería usar funciones de búsqueda"
    assert usadas - definidas == set()


def test_estan_todas_las_migraciones_que_cita_el_readme() -> None:
    citadas = re.findall(r"\| `(\d{3}_\w+\.sql)` \|", (SQL / "README.md").read_text("utf-8"))

    assert citadas
    assert [nombre for nombre in citadas if not (SQL / nombre).is_file()] == []
