"""Lectura de la evidencia cruda de PotterDB (`data/raw/potterdb`, §4.2 paso 1).

Solo se lee la última copia confirmada de cada página, la que señala `indice.json`.
"""

import json
import logging
from collections.abc import Iterator, Mapping
from pathlib import Path

from app.core.errors import SourceNotImportedError
from app.core.rutas import confinada
from app.models.fuentes import RecursoFuente
from app.services.potterdb import INDICE

logger = logging.getLogger("anuario.importacion")


class FuenteJson:
    """Recursos `character` guardados por la importación; no toca la red ni escribe."""

    def __init__(self, directorio: Path) -> None:
        """Recibe la raíz de `data/raw/potterdb`."""

        self._directorio = directorio

    def _indice(self) -> dict[int, Mapping[str, str]]:
        """Índice de páginas descargadas; error si aún no se ha importado."""
        try:
            datos = json.loads((self._directorio / INDICE).read_text(encoding="utf-8"))
            return {int(numero): meta for numero, meta in datos["paginas"].items()}
        except (OSError, ValueError, KeyError, TypeError, AttributeError):
            raise SourceNotImportedError() from None

    def recursos(self) -> Iterator[RecursoFuente]:
        """Recorre las páginas en orden; una página ilegible se avisa y se salta."""

        for numero, meta in sorted(self._indice().items()):
            try:
                ruta = confinada(self._directorio, meta["fichero"])
                if ruta is None:
                    raise ValueError("fuera de la carpeta de evidencia")
                datos = json.loads(ruta.read_bytes())["data"]
            except (OSError, ValueError, KeyError, TypeError):
                logger.warning("pagina_evidencia_ilegible", extra={"pagina": numero})
                continue
            for recurso in datos:
                if not isinstance(recurso, dict):
                    continue
                atributos = recurso.get("attributes")
                slug = atributos.get("slug") if isinstance(atributos, dict) else None
                identificador = recurso.get("id")
                yield RecursoFuente(
                    slug=slug if isinstance(slug, str) else None,
                    potterdb_id=identificador if isinstance(identificador, str) else None,
                    pagina=numero,
                    sha256=meta.get("sha256"),
                    descargada_en=meta.get("descargada_en"),
                    recurso=recurso,
                )

    def buscar(self, slug: str, potterdb_id: str | None = None) -> RecursoFuente | None:
        """Por `potterdb_id` si se conoce y, si no aparece, por el slug de la fuente."""

        por_slug: RecursoFuente | None = None
        for recurso in self.recursos():
            if potterdb_id is not None and recurso.potterdb_id == potterdb_id:
                return recurso
            if por_slug is None and recurso.slug == slug:
                if potterdb_id is None:
                    return recurso
                por_slug = recurso
        return por_slug
