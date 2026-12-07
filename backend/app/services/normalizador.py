"""Normalizador de personajes de PotterDB (contrato §4.2, issue #8).

Aplica las reglas de limpieza de la fuente con el módulo compartido `limpieza`: NFC, trim,
nulos y el texto «null» como NULL, alias sin vacíos ni duplicados, nombres que no sean
solo números, casa del catálogo y `vivo` derivado de `died`. El slug nunca colisiona: si
la fuente no trae uno utilizable se deriva del `potterdb_id`, y dos fichas distintas de
la misma pasada reciben sufijos `-2`, `-3`…
"""

import hashlib
import json
import logging
from collections.abc import Mapping
from typing import Any, Final

from app.core.limpieza import (
    CASAS,
    MAX_MADERA,
    MAX_NOMBRE,
    url_imagen,
)
from app.core.limpieza import (
    lista as limpiar_lista,
)
from app.core.limpieza import (
    nombre as limpiar_nombre,
)
from app.core.limpieza import (
    slug as limpiar_slug,
)
from app.core.limpieza import (
    texto as limpiar_texto,
)
from app.models.personaje import FichaFuente, Varita
from app.repositories.postgres import CAMPOS_FUENTE

logger = logging.getLogger("anuario.importacion")

#: Las cuatro casas de la tabla `casa`; una casa desconocida descarta el personaje.
CASAS_FUENTE: Final[dict[str, str]] = CASAS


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


def _texto_corto(valor: Any) -> str | None:
    """Texto de la fuente recortado a la longitud real de la columna `varchar(60)`."""

    limpio = limpiar_texto(valor)
    return None if limpio is None else limpio[:MAX_MADERA].strip() or None


def _varita(attributes: Mapping[str, Any]) -> Varita | None:
    """`attributes.wand` (anidado) → `varita.madera`, `nucleo`, `longitud_cm`."""

    datos = attributes.get("wand")
    if not isinstance(datos, Mapping):
        return None
    longitud = _numero(datos.get("length"))
    varita = Varita(
        madera=_texto_corto(datos.get("wood")),
        nucleo=_texto_corto(datos.get("core")),
        longitud_cm=longitud if longitud is None or 0 <= longitud <= 999.9 else None,
    )
    return None if varita == Varita() else varita


def _huella(ficha: FichaFuente) -> str:
    """row_hash de §4.2.1: solo los campos de fuente, para que repetir dé 0 altas."""

    contenido = ficha.model_dump(mode="json", include=set(CAMPOS_FUENTE))
    serializado = json.dumps(contenido, ensure_ascii=False, sort_keys=True)
    return hashlib.sha256(serializado.encode("utf-8")).hexdigest()


class Normalizador:
    """Recurso `character` de PotterDB (JSON:API) → `FichaFuente` de PostgreSQL."""

    def __init__(self) -> None:
        #: Slugs ya emitidos en esta pasada, para que no choquen entre sí.
        self._slugs: dict[str, str] = {}

    def _slug_unico(self, base: str, potterdb_id: str) -> str:
        """Slug libre: el mismo personaje conserva el suyo y otro recibe un sufijo."""

        propietario = self._slugs.get(base)
        if propietario is None or propietario == potterdb_id:
            self._slugs[base] = potterdb_id
            return base
        numero = 2
        while True:
            candidato = f"{base[:114]}-{numero}"
            dueño = self._slugs.get(candidato)
            if dueño is None or dueño == potterdb_id:
                self._slugs[candidato] = potterdb_id
                return candidato
            numero += 1

    def ficha(self, recurso: Mapping[str, Any]) -> FichaFuente | None:
        """Devuelve la ficha lista para el upsert, o None si el recurso se descarta.

        Se descarta lo que la tabla no puede guardar: sin `potterdb_id`, sin un nombre con
        letras, con un nombre que no cabe en el modelo o con una casa fuera del catálogo.
        """

        attributes = recurso.get("attributes")
        if not isinstance(attributes, Mapping):
            return None
        potterdb_id = limpiar_texto(recurso.get("id"))
        nombre = limpiar_nombre(attributes.get("name"))
        if potterdb_id is None or nombre is None or len(nombre) > MAX_NOMBRE:
            logger.debug("ficha_descartada", extra={"potterdb_id": potterdb_id, "motivo": "nombre"})
            return None

        casa = None
        casa_fuente = limpiar_texto(attributes.get("house"))
        if casa_fuente is not None:
            casa = CASAS.get(casa_fuente.casefold())
            if casa is None:
                logger.debug(
                    "ficha_descartada",
                    extra={"potterdb_id": potterdb_id, "motivo": f"casa {casa_fuente}"},
                )
                return None

        original = attributes.get("name")
        # Orden del slug: el de la fuente, si no el nombre, y si no el potterdb_id.
        base = limpiar_slug(attributes.get("slug") or nombre, respaldo=potterdb_id)
        ficha = FichaFuente(
            potterdb_id=potterdb_id,
            slug=self._slug_unico(base, potterdb_id),
            nombre=nombre,
            row_hash="",
            nombre_original=original if isinstance(original, str) else None,
            especie=limpiar_texto(attributes.get("species")),
            genero=limpiar_texto(attributes.get("gender")),
            casa=casa,
            patronus=limpiar_texto(attributes.get("patronus")),
            vivo=False if limpiar_texto(attributes.get("died")) is not None else None,
            alias=limpiar_lista(attributes.get("alias_names")),
            varita=_varita(attributes),
            retrato_url=url_imagen(attributes.get("image")),
        )
        return ficha.model_copy(update={"row_hash": _huella(ficha)})
