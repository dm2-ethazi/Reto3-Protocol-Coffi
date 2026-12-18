"""Descripciones propias de los personajes de la sala de Unity (pliego 4.8.1).

PotterDB no trae descripción, así que los textos viven en `app/datos/descripciones_sala.json`.
Cada importación rellena las que estén vacías y nunca pisa un texto escrito a mano.
"""

import json
from pathlib import Path
from typing import Final, Protocol

FICHERO: Final[Path] = Path(__file__).resolve().parent.parent / "datos" / "descripciones_sala.json"


class AlmacenDescripciones(Protocol):
    """Lo único que se necesita del repositorio de personajes."""

    def completar_descripcion(self, slug: str, texto: str) -> bool:
        """Escribe el texto si la descripción está vacía; devuelve si ha cambiado."""


def leer_descripciones(fichero: Path = FICHERO) -> dict[str, str]:
    """Textos por slug, sin espacios sobrantes."""

    datos: dict[str, str] = json.loads(fichero.read_text(encoding="utf-8"))
    return {slug: texto.strip() for slug, texto in datos.items()}


def completar_descripciones(repo: AlmacenDescripciones) -> int:
    """Rellena las descripciones vacías y devuelve cuántas ha escrito."""

    return sum(repo.completar_descripcion(s, t) for s, t in leer_descripciones().items())
