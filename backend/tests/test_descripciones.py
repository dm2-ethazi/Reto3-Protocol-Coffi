"""Descripciones de la sala de Unity: textos completos y sin pisar los editados."""

import json
from pathlib import Path

from app.services.descripciones import completar_descripciones, leer_descripciones

EXPOSITORES = (
    Path(__file__).resolve().parents[2] / "unity/Assets/_Anuario/Resources/Expositores.json"
)


class RepoFalso:
    """Guarda descripciones por slug con la misma regla que el SQL: solo si está vacía."""

    def __init__(self, filas: dict[str, str | None]) -> None:
        self.filas = filas

    def completar_descripcion(self, slug: str, texto: str) -> bool:
        if slug not in self.filas or (self.filas[slug] or "").strip():
            return False
        self.filas[slug] = texto
        return True


def test_hay_un_texto_de_120_a_160_caracteres_por_expositor() -> None:
    textos = leer_descripciones()
    slugs = json.loads(EXPOSITORES.read_text(encoding="utf-8-sig"))["slugs"]

    assert set(textos) == set(slugs)
    assert all(120 <= len(texto) <= 160 for texto in textos.values())


def test_rellena_las_vacias_y_respeta_las_editadas() -> None:
    repo = RepoFalso({"harry-potter": None, "luna-lovegood": " ", "draco-malfoy": "A mano"})

    assert completar_descripciones(repo) == 2
    assert repo.filas["draco-malfoy"] == "A mano"
    assert completar_descripciones(repo) == 0
