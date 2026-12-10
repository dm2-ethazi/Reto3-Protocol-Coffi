"""Rellena `rol` en los personajes ya importados, desde la evidencia de PotterDB.

    uv run python -m app.cli.roles --fuente data/raw/potterdb            # simulación
    uv run python -m app.cli.roles --fuente data/raw/potterdb --aplicar  # escribe

El rol es un campo propio de la aplicación: la importación nunca lo escribe (§4.2.2).
Por eso estaba vacío en 5 502 de 5 503 filas y el anuario solo mostraba la única fila
que alguien había editado a mano. Este comando lo rellena solo donde es NULL, con una
regla explícita y repetible:

* `profesorado`: alguna de sus ocupaciones o títulos es de la plantilla de Hogwarts
  (professor, headmaster, headmistress, teacher, matron, librarian, instructor).
* `alumnado`: tiene casa, es decir, consta como alumno o exalumno de Hogwarts.
* `resto`: ni una cosa ni la otra.

No toca las filas que ya tienen rol (una edición a mano manda) ni las borradas.
"""

from __future__ import annotations

import argparse
import json
import sys
from collections.abc import Iterable, Sequence
from pathlib import Path
from typing import Any, Final

from app.core.config import get_settings
from app.repositories.conexion import conectar

#: Señales de plantilla de Hogwarts en `jobs` y `titles` (texto ya en minúsculas).
SENALES_PROFESORADO: Final[tuple[str, ...]] = (
    "professor",
    "headmaster",
    "headmistress",
    "teacher",
    "matron",
    "librarian",
    "instructor",
    "head of hogwarts",
    "hogwarts staff",
)

_ACTUALIZAR: Final[str] = (
    "UPDATE personaje SET rol = %s, actualizado_en = now()"
    " WHERE potterdb_id = %s AND rol IS NULL AND borrado_en IS NULL"
)


def clasificar(attributes: dict[str, Any]) -> str:
    """Rol deducido de una ficha de PotterDB, con la regla documentada arriba."""

    puestos = [str(valor) for valor in attributes.get("jobs") or []]
    puestos += [str(valor) for valor in attributes.get("titles") or []]
    texto = " ".join(puestos).casefold()
    if any(senal in texto for senal in SENALES_PROFESORADO):
        return "profesorado"
    if attributes.get("house"):
        return "alumnado"
    return "resto"


def _paginas(fuente: Path) -> Iterable[dict[str, Any]]:
    """Páginas JSON:API de la evidencia, en cualquier distribución de carpetas."""

    rutas = sorted(fuente.rglob("pagina-*.json")) or sorted(fuente.glob("*.json"))
    for ruta in rutas:
        if ruta.name == "indice.json":
            continue
        try:
            datos = json.loads(ruta.read_text(encoding="utf-8"))
        except (OSError, ValueError):
            continue
        contenido = datos.get("data", []) if isinstance(datos, dict) else []
        if isinstance(contenido, dict):
            contenido = [contenido]
        yield from (recurso for recurso in contenido if isinstance(recurso, dict))


def roles_de_evidencia(fuente: Path) -> dict[str, str]:
    """`potterdb_id → rol` de toda la evidencia; la última página manda."""

    roles: dict[str, str] = {}
    for recurso in _paginas(fuente):
        attributes = recurso.get("attributes")
        identificador = recurso.get("id")
        if not isinstance(attributes, dict) or not isinstance(identificador, str):
            continue
        roles[identificador] = clasificar(attributes)
    return roles


def aplicar(roles: dict[str, str], dsn: str) -> dict[str, int]:
    """Escribe los roles que faltan; devuelve cuántas filas cambió cada clase."""

    cambios = {"alumnado": 0, "profesorado": 0, "resto": 0}
    conexion = conectar(dsn)
    try:
        cursor = conexion.cursor()
        try:
            for potterdb_id, valor in roles.items():
                cursor.execute(_ACTUALIZAR, (valor, potterdb_id))
                cambios[valor] += int(cursor.rowcount or 0)
        finally:
            cursor.close()
        conexion.commit()
    except Exception:
        conexion.rollback()
        raise
    finally:
        conexion.close()
    return cambios


def main(argv: Sequence[str] | None = None) -> int:
    """Entrada de consola: 0 si fue bien, 2 si falta la fuente o la base de datos."""

    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument(
        "--fuente",
        type=Path,
        default=None,
        help="carpeta de la evidencia cruda (por defecto, data/raw/potterdb)",
    )
    parser.add_argument(
        "--aplicar",
        action="store_true",
        help="escribe en PostgreSQL; sin esta opción solo simula",
    )
    args = parser.parse_args(argv)

    settings = get_settings()
    fuente = args.fuente or settings.potterdb_dir
    if not fuente.is_dir():
        print(f"No existe la evidencia: {fuente}", file=sys.stderr)
        return 2

    roles = roles_de_evidencia(fuente)
    valores = list(roles.values())
    resumen: dict[str, Any] = {
        "fuente": str(fuente),
        "personajes_en_evidencia": len(roles),
        "por_clase": {clase: valores.count(clase) for clase in sorted(set(valores))},
        "aplicado": args.aplicar,
    }
    if args.aplicar:
        if not settings.database_url:
            print("Falta DATABASE_URL para escribir los roles", file=sys.stderr)
            return 2
        resumen["filas_actualizadas"] = aplicar(roles, settings.database_url)
    print(json.dumps(resumen, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":  # pragma: no cover - entrada de consola
    raise SystemExit(main())
