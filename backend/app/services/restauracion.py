"""Restauración por almacén de campos editados a su valor de PotterDB (§4.2.2).

El servicio no confirma: escribe PostgreSQL sin confirmar y BaseX al final, en una sola
actualización. Si BaseX falla, quien llama revierte y no queda nada a medias.
"""

import logging
from collections.abc import Sequence

from app.core.errors import (
    BaseXUnavailableError,
    SourceNotImportedError,
    ValidationFailedError,
)
from app.core.limpieza import vivo_de
from app.models.documento import CAMPOS_FUENTE_XML
from app.models.personaje import Personaje
from app.models.restauracion import Restaurados
from app.repositories.postgres import CAMPOS_FUENTE, RepositorioPostgres
from app.services.evidencia import FuenteJson
from app.services.normalizador import Normalizador
from app.services.xml import ServicioXml, ficha_desde_potterdb

logger = logging.getLogger("anuario.characters")


class ServicioRestauracion:
    """Decide qué campos están marcados en cada almacén y les devuelve el valor de fuente."""

    def __init__(
        self, repo: RepositorioPostgres, xml: ServicioXml | None, fuente: FuenteJson
    ) -> None:
        """Recibe el repositorio de la petición, BaseX (o None) y la evidencia cruda."""

        self._repo = repo
        self._xml = xml
        self._fuente = fuente

    def restaurar(
        self, slug: str, campos: Sequence[str]
    ) -> tuple[Personaje, Restaurados, list[str]]:
        """(ficha, restaurados por almacén, omitidos por no estar editados)."""

        pedidos = list(dict.fromkeys(campos))
        ajenos = [c for c in pedidos if c not in CAMPOS_FUENTE and c not in CAMPOS_FUENTE_XML]
        if ajenos:
            raise ValidationFailedError(
                f"Campos no restaurables: {', '.join(ajenos)}. "
                f"Se pueden restaurar: {', '.join((*CAMPOS_FUENTE, *CAMPOS_FUENTE_XML))}"
            )
        personaje = self._repo.detalle(slug)
        marcados = {marca.campo for marca in personaje.campos_editados}
        postgres = [c for c in pedidos if c in CAMPOS_FUENTE and c in marcados]
        documentales = [c for c in pedidos if c in CAMPOS_FUENTE_XML]
        if documentales and self._xml is None:
            raise BaseXUnavailableError("La capa XML no está configurada")

        abierto = None
        # nombre, alias y casa tienen copia en el documento: hay que refrescarla.
        copias = {"nombre", "alias", "casa"}.intersection(postgres)
        if self._xml is not None and (documentales or copias):
            abierto = self._xml.abrir(slug)
        editados = abierto[1].editados() if abierto else set()
        xml = [c for c in documentales if c in editados]
        restaurados = Restaurados(postgres=postgres, xml=xml)
        omitidos = [c for c in pedidos if c not in postgres and c not in xml]
        if not postgres and not xml:
            return personaje, restaurados, omitidos

        recurso = self._fuente.buscar(slug, personaje.potterdb_id)
        ficha = Normalizador().ficha(recurso.recurso) if recurso else None
        narrativa = ficha_desde_potterdb(recurso.recurso) if recurso else None
        if (postgres and ficha is None) or (xml and narrativa is None):
            raise SourceNotImportedError(f"«{slug}» no está en la evidencia de PotterDB")

        if postgres and ficha is not None:
            personaje = self._repo.restaurar(slug, ficha, postgres)
        valores = {c: getattr(narrativa, c) for c in xml}
        if "muerte" in valores:
            self._repo.actualizar_vivo(slug, vivo_de(valores["muerte"]))
            personaje = self._repo.detalle(slug)
        mover = "casa" in postgres
        if self._xml is not None and abierto is not None and (xml or copias):
            self._xml.restaurar(
                *abierto,
                valores,
                nombre=personaje.nombre,
                alias=personaje.alias,
                casa=personaje.casa,
                mover=mover,
            )
        logger.info(
            "campos_restaurados",
            extra={"slug": slug, "postgres": postgres, "xml": xml, "omitidos": omitidos},
        )
        return personaje, restaurados, omitidos
