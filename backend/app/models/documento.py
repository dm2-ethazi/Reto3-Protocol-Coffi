"""Ficha documental en BaseX (contrato §4.4, §4.2.2): modelos sin transporte ni XQuery."""

from datetime import datetime
from typing import Any, Final, Literal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, field_validator

from app.core.limpieza import MAX_ALIASES, MAX_FAMILIA, MAX_PUESTOS, limitar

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

    @field_validator("alias", mode="before")
    @classmethod
    def _alias_cortos(cls, valor: object) -> object:
        """Como mucho tres alias, como en la ficha de PostgreSQL."""

        return limitar(valor, MAX_ALIASES) if isinstance(valor, list) else valor

    @field_validator("familia", mode="before")
    @classmethod
    def _familia_corta(cls, valor: object) -> object:
        """Como mucho cinco familiares: el documento no crece sin tope."""

        return limitar(valor, MAX_FAMILIA) if isinstance(valor, list) else valor

    @field_validator("puestos", mode="before")
    @classmethod
    def _puestos_cortos(cls, valor: object) -> object:
        """Como mucho tres puestos por personaje."""

        return limitar(valor, MAX_PUESTOS) if isinstance(valor, list) else valor

    def editados(self) -> set[str]:
        """Campos documentales que llevan marca de edición manual en `control`."""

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

    @field_validator("alias", mode="before")
    @classmethod
    def _alias_cortos(cls, valor: object) -> object:
        """Recorta la lista de alias a su máximo."""
        return limitar(valor, MAX_ALIASES) if isinstance(valor, list) else valor

    @field_validator("familia", mode="before")
    @classmethod
    def _familia_corta(cls, valor: object) -> object:
        """Recorta la lista de familiares a su máximo."""
        return limitar(valor, MAX_FAMILIA) if isinstance(valor, list) else valor

    @field_validator("puestos", mode="before")
    @classmethod
    def _puestos_cortos(cls, valor: object) -> object:
        """Recorta la lista de puestos a su máximo."""
        return limitar(valor, MAX_PUESTOS) if isinstance(valor, list) else valor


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


# --- /sources/xml (#13) ---------------------------------------------------------------

# Claves copiadas o de control que el documento guarda pero que no se escriben por la capa
# XML: la identidad entra por /characters y el control lo escribe la API (§4.4).
CAMPOS_SOLO_LECTURA_XML: Final[frozenset[str]] = frozenset(
    {
        "slug",
        "nombre",
        "alias",
        "casa",
        "potterdb_id",
        "potterdb-id",
        "import_id",
        "import-id",
        "actualizado_en",
        "actualizado-en",
        "control",
        "vivo",
    }
)


class EdicionDocumental(BaseModel):
    """Cuerpo de PUT /sources/xml/characters/{slug}: solo los seis campos documentales.

    Se aplica lo que llega (PUT parcial). Un texto vacío o `null` retira el campo y una
    lista vacía, también. Cualquier otra clave se rechaza: nombre, alias o casa con
    XML_FIELD_READ_ONLY y el resto con VALIDATION_ERROR.
    """

    model_config = ConfigDict(
        extra="allow",
        json_schema_extra={
            "examples": [{"resena": "Buscador de Gryffindor.", "familia": ["James Potter"]}]
        },
    )

    resena: str | None = Field(default=None, max_length=4000)
    nacimiento: str | None = Field(default=None, max_length=500)
    muerte: str | None = Field(default=None, max_length=500)
    familia: list[str] | None = Field(default=None, max_length=200)
    puestos: list[str] | None = Field(default=None, max_length=200)
    titulos: list[str] | None = Field(default=None, max_length=200)

    @field_validator("familia", mode="before")
    @classmethod
    def _familia_corta(cls, valor: object) -> object:
        """Un PUT o una Q4 con más familiares conserva solo los cinco primeros."""

        return limitar(valor, MAX_FAMILIA) if isinstance(valor, list) else valor

    @field_validator("puestos", mode="before")
    @classmethod
    def _puestos_cortos(cls, valor: object) -> object:
        """Un PUT o una Q4 con más puestos conserva solo los tres primeros."""

        return limitar(valor, MAX_PUESTOS) if isinstance(valor, list) else valor


class AltaDocumental(EdicionDocumental):
    """Cuerpo de POST /sources/xml/characters: ficha de un personaje que no la tiene.

    Nombre, alias, casa y potterdb_id se copian de PostgreSQL; aquí solo llegan el slug y
    los campos documentales.
    """

    model_config = ConfigDict(
        extra="allow",
        json_schema_extra={"examples": [{"slug": "harry-potter", "nacimiento": "31 July 1980"}]},
    )

    slug: str = Field(min_length=1, max_length=120, pattern=r"^[a-z0-9]+(?:-[a-z0-9]+)*$")


class VistaDocumento(BaseModel):
    """Respuesta de las escrituras en /sources/xml: documento releído de BaseX."""

    slug: str
    coleccion: str
    ruta: str
    documento: DocumentoPersonaje
    vivo: bool | None = Field(
        default=None,
        description="Proyección recalculada en PostgreSQL: false si hay muerte, null si no",
    )


IdConsulta = Literal["Q1", "Q2", "Q3", "Q4", "Q5", "Q6"]


class ConsultaXml(BaseModel):
    """Cuerpo de POST /sources/xml/query: identificador del catálogo y sus parámetros.

    Nunca se envía XQuery: cada identificador tiene su consulta fija en el repositorio.
    """

    model_config = ConfigDict(
        json_schema_extra={
            "examples": [
                {"query": "Q1", "variables": {"casa": "Gryffindor"}},
                {
                    "query": "Q4",
                    "variables": {
                        "slug": "harry-potter",
                        "campo": "resena",
                        "valor": "El niño que vivió",
                    },
                },
            ]
        }
    )

    query: str = Field(max_length=2000, description="Q1 a Q6")
    variables: dict[str, str] = Field(default_factory=dict)


class ResultadoConsulta(BaseModel):
    """Filas que devuelve una consulta del catálogo."""

    query: IdConsulta
    descripcion: str
    variables: dict[str, str]
    total: int
    filas: list[dict[str, Any]]
