"""Carga la narrativa de PotterDB en BaseX desde el JSON de evidencia (#12).

    uv run python -m app.cli.narrativa data/raw/potterdb
    uv run python -m app.cli.narrativa pagina-1.json pagina-2.json

Lee páginas JSON:API ya guardadas (nunca llama a PotterDB) y crea o regenera el
documento de cada personaje con la regla de marcas de §4.2.2. Imprime un informe
JSON con altas, actualizaciones, sin cambios, descartes y conservados por edición.
"""

import argparse
import json
import sys
from collections.abc import Iterator, Sequence
from pathlib import Path
from typing import Any

from app.core.config import get_settings
from app.core.errors import AnuarioError
from app.repositories.basex import crear_repositorio_basex
from app.services.xml import ServicioXml, ficha_desde_potterdb


def _paginas(rutas: Sequence[Path]) -> Iterator[Path]:
    """Expande la lista de argumentos: un directorio aporta sus `*.json` en orden."""

    for ruta in rutas:
        if ruta.is_dir():
            yield from sorted(ruta.glob("*.json"))
        else:
            yield ruta


def _personajes(pagina: Path) -> list[dict[str, Any]]:
    """Saca los personajes de una página JSON:API, tolerando lista suelta u objeto único."""

    datos = json.loads(pagina.read_text(encoding="utf-8"))
    contenido = datos.get("data", []) if isinstance(datos, dict) else datos
    if isinstance(contenido, dict):
        contenido = [contenido]
    return [p for p in contenido if isinstance(p, dict)]


def cargar(servicio: ServicioXml, rutas: Sequence[Path]) -> dict[str, Any]:
    """Recorre las páginas y devuelve el informe; un fallo de BaseX corta la carga."""

    informe: dict[str, Any] = {
        "paginas": 0,
        "alta": 0,
        "actualizacion": 0,
        "sin_cambios": 0,
        "descartes": 0,
        "movidos": 0,
        "conservados_por_edicion": 0,
        "errores": [],
    }
    for pagina in _paginas(rutas):
        informe["paginas"] += 1
        for personaje in _personajes(pagina):
            ficha = ficha_desde_potterdb(personaje)
            if ficha is None:
                informe["descartes"] += 1
                continue
            try:
                resultado = servicio.cargar_narrativa(ficha)
            except AnuarioError as exc:
                if exc.code.value == "BASEX_UNAVAILABLE":
                    raise
                informe["errores"].append({"slug": ficha.slug, "code": exc.code.value})
                continue
            informe[resultado.accion] += 1
            informe["movidos"] += int(resultado.movido_desde is not None)
            informe["conservados_por_edicion"] += len(resultado.conservados_por_edicion)
    return informe


def main(argv: Sequence[str] | None = None) -> int:
    """Entrada de consola: 0 si todo fue bien, 1 con incidencias y 2 si falta BaseX."""

    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0] if __doc__ else None)
    parser.add_argument("rutas", nargs="+", type=Path, help="Ficheros JSON o directorios")
    args = parser.parse_args(argv)

    repositorio = crear_repositorio_basex(get_settings())
    if repositorio is None:
        print("Falta BASEX_PASSWORD en .env", file=sys.stderr)
        return 2
    try:
        informe = cargar(ServicioXml(repositorio), args.rutas)
    except AnuarioError as exc:
        print(f"{exc.code.value}: {exc.message}", file=sys.stderr)
        return 1
    print(json.dumps(informe, ensure_ascii=False, indent=2))
    return 0 if not informe["errores"] else 1


if __name__ == "__main__":  # pragma: no cover
    raise SystemExit(main())
