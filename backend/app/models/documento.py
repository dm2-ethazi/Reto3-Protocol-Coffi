"""Ficha documental en BaseX (contrato §4.4, §4.2.2): modelos sin transporte ni XQuery."""

from datetime import datetime
from typing import Final, Literal
from uuid import UUID

from pydantic import BaseModel, Field

# Campos documentales que vienen de PotterDB y pueden llevar marca en control.
CAMPOS_FUENTE_XML: Final[tuple[str, ...]] = (
    "nacimiento",
    "muerte",
    "familia",
    "puestos",
    "titulos",
)

# Los seis que el documento posee: los de fuente más la reseña, siempre local.
CAMPOS_DOCUMENTALES: Final[tuple[str, ...]] = (*CAMPOS_FUENTE_XML, "resena")

CampoFuenteXml = Literal["nacimiento", "muerte", "familia", "puestos", "titulos"]


class CampoControl(BaseModel):
    """Marca de un campo documental editado por una persona."""

    nombre: CampoFuenteXml
    editado: bool = True
    actualizado_en: datetime


class DocumentoPersonaje(BaseModel):
    """Documento anuario/<casa>/<slug>.xml ya interpretado."""

    slug: str
    potterdb_id: str | None = None
    import_id: UUID | None = None
    actualizado_en: datetime
    nombre: str
    alias: list[str] = Field(default_factory=list)
    nacimiento: str | None = None
    muerte: str | None = None
    familia: list[str] = Field(default_factory=list)
    puestos: list[str] = Field(default_factory=list)
    titulos: list[str] = Field(default_factory=list)
    resena: str | None = None
    control: list[CampoControl] = Field(default_factory=list)

    def editados(self) -> set[str]:
        return {campo.nombre for campo in self.control if campo.editado}


class FichaNarrativa(BaseModel):
    """Lo que la importación aporta al documento: claves copiadas y campos de fuente.

    `casa` es la casa final de PostgreSQL (con su marca ya aplicada): decide la
    colección. La reseña y la marca no vienen nunca de la fuente.
    """

    slug: str
    casa: str | None = None
    potterdb_id: str | None = None
    import_id: UUID | None = None
    nombre: str
    alias: list[str] = Field(default_factory=list)
    nacimiento: str | None = None
    muerte: str | None = None
    familia: list[str] = Field(default_factory=list)
    puestos: list[str] = Field(default_factory=list)
    titulos: list[str] = Field(default_factory=list)


class ResultadoNarrativa(BaseModel):
    """Informe de un documento cargado (§4.2.2 pasos 4 y 5)."""

    slug: str
    accion: Literal["alta", "actualizacion", "sin_cambios"]
    coleccion: str
    movido_desde: str | None = Field(
        default=None, description="Colección anterior si la casa ha cambiado"
    )
    conservados_por_edicion: list[str] = Field(
        default_factory=list,
        description="Campos marcados en control cuyo valor de fuente era distinto",
    )
    vivo: bool | None = Field(
        default=None,
        description="Proyección derivada de la muerte: false si hay muerte, null si no",
    )


class ClaveDocumento(BaseModel):
    """Claves de un documento para verify y la traza: (slug, casa, potterdb_id)."""

    slug: str
    coleccion: str
    potterdb_id: str | None
    ruta: str
