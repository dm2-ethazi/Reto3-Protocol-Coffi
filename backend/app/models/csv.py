"""Modelos del CSV de personajes (contrato §4.3, issue #9).

El CSV es una proyección regenerable de PostgreSQL: 23 columnas, UTF-8 sin BOM, coma y
RFC 4180, con `\\N` para NULL. Los arrays y los tipos compuestos viajan como JSON para
que una coma, una comilla o un salto de línea no rompan el campo.
"""

from datetime import datetime
from typing import Final, Literal, Self
from uuid import UUID

from pydantic import BaseModel, Field, field_validator, model_validator

from app.models.personaje import CampoEditado, Ubicacion, Varita

COLUMNAS_CSV: Final[tuple[str, ...]] = (
    "id",
    "slug",
    "nombre",
    "nombre_original",
    "casa",
    "rol",
    "descripcion",
    "vivo",
    "alias",
    "varita",
    "ubicacion",
    "retrato_ref",
    "video_ref",
    "video_duracion_s",
    "import_id",
    "actualizado_en",
    "row_hash",
    "borrado_en",
    "campos_editados",
    "potterdb_id",
    "especie",
    "genero",
    "patronus",
)

#: Marca de NULL del contrato: la barra invertida es literal, no un salto de línea.
NULO: Final[str] = r"\N"

SLUG_PATTERN: Final[str] = r"^[a-z0-9]+(-[a-z0-9]+)*$"

ModoCsv = Literal["empty", "merge", "dry-run"]


class FichaCsv(BaseModel):
    """Fila del CSV ya validada.

    El `id` del fichero se ignora: lo asigna PostgreSQL y el emparejamiento es por
    `slug` (y, si falta, por `potterdb_id`), como en §4.2.1.
    """

    slug: str = Field(min_length=1, max_length=120, pattern=SLUG_PATTERN)
    nombre: str = Field(min_length=1)
    row_hash: str = Field(min_length=1)
    potterdb_id: str | None = None
    nombre_original: str | None = None
    especie: str | None = None
    genero: str | None = None
    casa: str | None = Field(default=None, max_length=20)
    rol: str | None = Field(default=None, max_length=30)
    descripcion: str | None = None
    patronus: str | None = None
    vivo: bool | None = None
    alias: list[str] = Field(default_factory=list)
    varita: Varita | None = None
    ubicacion: Ubicacion | None = None
    retrato_ref: str | None = None
    video_ref: str | None = None
    video_duracion_s: int | None = Field(default=None, ge=1, le=60)
    import_id: UUID | None = None
    actualizado_en: datetime | None = None
    borrado_en: datetime | None = None
    campos_editados: list[CampoEditado] = Field(default_factory=list)

    @field_validator("potterdb_id")
    @classmethod
    def _potterdb_id_no_vacio(cls, valor: str | None) -> str | None:
        """La columna es única y no admite la cadena vacía (migración 006)."""

        if valor is not None and not valor.strip():
            raise ValueError("potterdb_id no puede estar vacío")
        return valor

    @field_validator("alias")
    @classmethod
    def _alias_sin_vacios(cls, valor: list[str]) -> list[str]:
        """`personaje_alias_sin_vacios` prohíbe la cadena vacía dentro del array."""

        if any(not elemento.strip() for elemento in valor):
            raise ValueError("alias no admite elementos vacíos")
        return valor

    @model_validator(mode="after")
    def _ubicacion_en_rango(self) -> Self:
        """Mismo rango que `personaje_ubicacion_completa`, pero antes de escribir."""

        if self.ubicacion is None:
            return self
        if not -90 <= self.ubicacion.latitud <= 90:
            raise ValueError("la latitud debe estar entre -90 y 90")
        if not -180 <= self.ubicacion.longitud <= 180:
            raise ValueError("la longitud debe estar entre -180 y 180")
        if not self.ubicacion.nombre_lugar.strip():
            raise ValueError("el nombre del lugar no puede estar vacío")
        return self


class InformeCsv(BaseModel):
    """Resultado de POST /imports/csv: qué habría cambiado o qué cambió."""

    import_id: UUID
    modo: ModoCsv
    filas: int = Field(ge=0)
    altas: int = Field(ge=0)
    actualizaciones: int = Field(ge=0)
    sin_cambios: int = Field(ge=0)
    conservados_por_edicion: int = Field(ge=0)
    duracion_ms: int = Field(ge=0)
