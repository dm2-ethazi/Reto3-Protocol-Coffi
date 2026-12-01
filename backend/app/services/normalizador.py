"""Normalizador de personajes de PotterDB (contrato §4.2, issue #8).

Aplica las reglas de limpieza de la fuente: `attributes.wand` se aplana al tipo compuesto,
los nulos y las cadenas vacías son NULL (nunca el texto «null»), los alias quedan sin
vacíos ni duplicados, el texto va en NFC con trim, la casa se contrasta con el catálogo y
`vivo` se deriva de `died` (vacío = desconocido). El nombre de la fuente se conserva en
`nombre_original`.
"""

import hashlib
import json
import logging
import re
import unicodedata
from collections.abc import Mapping
from typing import Any, Final

from app.models.personaje import FichaFuente, Varita
from app.repositories.postgres import CAMPOS_FUENTE

logger = logging.getLogger("anuario.importacion")

#: Las cuatro casas de la tabla `casa`; una casa desconocida descarta el personaje.
CASAS: Final[dict[str, str]] = {
    casa.casefold(): casa for casa in ("Gryffindor", "Hufflepuff", "Ravenclaw", "Slytherin")
}


def _texto(valor: Any) -> str | None:
    """NFC y trim; la cadena vacía y cualquier valor que no sea texto son NULL."""

    if not isinstance(valor, str):
        return None
    limpio = unicodedata.normalize("NFC", valor).strip()
    return limpio or None


def _numero(valor: Any) -> float | None:
    """Longitud de varita: admite número y texto con coma o punto decimal."""

    if isinstance(valor, bool) or valor is None:
        return None
    if isinstance(valor, int | float):
        return float(valor)
    if isinstance(valor, str):
        try:
            return float(valor.strip().replace(",", "."))
        except ValueError:
            return None
    return None


def _alias(valor: Any) -> list[str]:
    """Lista limpia, sin vacíos ni duplicados, conservando el orden de la fuente."""

    if not isinstance(valor, list):
        return []
    vistos: dict[str, str] = {}
    for elemento in valor:
        limpio = _texto(elemento)
        if limpio is not None:
            vistos.setdefault(limpio.casefold(), limpio)
    return list(vistos.values())


def _varita(attributes: Mapping[str, Any]) -> Varita | None:
    """`attributes.wand` (anidado) → `varita.madera`, `nucleo`, `longitud_cm`."""

    datos = attributes.get("wand")
    if not isinstance(datos, Mapping):
        return None
    varita = Varita(
        madera=_texto(datos.get("wood")),
        nucleo=_texto(datos.get("core")),
        longitud_cm=_numero(datos.get("length")),
    )
    return None if varita == Varita() else varita


def _slug(valor: Any, nombre: str) -> str:
    """Slug de la fuente o, si falta, derivado del nombre y sin acentos."""

    texto = _texto(valor) or nombre
    sin_acentos = (
        unicodedata.normalize("NFKD", texto).encode("ascii", "ignore").decode("ascii").lower()
    )
    return re.sub(r"[^a-z0-9]+", "-", sin_acentos).strip("-") or "sin-slug"


def _huella(ficha: FichaFuente) -> str:
    """row_hash de §4.2.1: solo los campos de fuente, para que repetir dé 0 altas."""

    contenido = ficha.model_dump(mode="json", include=set(CAMPOS_FUENTE))
    serializado = json.dumps(contenido, ensure_ascii=False, sort_keys=True)
    return hashlib.sha256(serializado.encode("utf-8")).hexdigest()


class Normalizador:
    """Recurso `character` de PotterDB (JSON:API) → `FichaFuente` de PostgreSQL."""

    def ficha(self, recurso: Mapping[str, Any]) -> FichaFuente | None:
        """Devuelve la ficha lista para el upsert, o None si el recurso se descarta.

        Se descarta lo que la tabla no puede guardar: sin `potterdb_id`, sin nombre o con
        una casa que no existe en el catálogo (la FK la rechazaría).
        """

        attributes = recurso.get("attributes")
        if not isinstance(attributes, Mapping):
            return None
        potterdb_id = _texto(recurso.get("id"))
        nombre = _texto(attributes.get("name"))
        if potterdb_id is None or nombre is None:
            logger.debug("ficha_descartada", extra={"potterdb_id": potterdb_id, "motivo": "nombre"})
            return None

        casa = None
        casa_fuente = _texto(attributes.get("house"))
        if casa_fuente is not None:
            casa = CASAS.get(casa_fuente.casefold())
            if casa is None:
                logger.debug(
                    "ficha_descartada",
                    extra={"potterdb_id": potterdb_id, "motivo": f"casa {casa_fuente}"},
                )
                return None

        original = attributes.get("name")
        ficha = FichaFuente(
            potterdb_id=potterdb_id,
            slug=_slug(attributes.get("slug"), nombre),
            nombre=nombre,
            row_hash="",
            nombre_original=original if isinstance(original, str) else None,
            especie=_texto(attributes.get("species")),
            genero=_texto(attributes.get("gender")),
            casa=casa,
            patronus=_texto(attributes.get("patronus")),
            vivo=False if _texto(attributes.get("died")) is not None else None,
            alias=_alias(attributes.get("alias_names")),
            varita=_varita(attributes),
        )
        return ficha.model_copy(update={"row_hash": _huella(ficha)})
