"""Cuerpo y respuesta de POST /characters/{slug}/restore-source (contrato §4.2.2)."""

from pydantic import BaseModel, ConfigDict, Field

from app.models.personaje import Personaje


class PeticionRestauracion(BaseModel):
    """Campos editados que vuelven a su valor de PotterDB."""

    model_config = ConfigDict(
        extra="forbid",
        json_schema_extra={"examples": [{"campos": ["nombre", "familia"]}]},
    )

    campos: list[str] = Field(min_length=1, max_length=30)


class Restaurados(BaseModel):
    """Campos restaurados en cada almacén."""

    postgres: list[str] = Field(default_factory=list)
    xml: list[str] = Field(default_factory=list)


class ResultadoRestauracion(BaseModel):
    """`omitidos` son los campos pedidos que no estaban marcados como editados."""

    restaurados: Restaurados
    omitidos: list[str]
    personaje: Personaje
