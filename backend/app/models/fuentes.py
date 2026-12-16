"""Vistas de solo lectura de las capas json y relational (contrato §3 y §4.8)."""

from datetime import datetime
from typing import Any
from uuid import UUID

from pydantic import BaseModel, Field

from app.models.personaje import CampoEditado, Ubicacion, Varita


class RecursoFuente(BaseModel):
    """Un `character` de PotterDB tal como está guardado, con la evidencia de su página."""

    slug: str | None
    potterdb_id: str | None
    pagina: int
    sha256: str | None
    descargada_en: str | None
    recurso: dict[str, Any] = Field(description="Objeto JSON:API sin modificar")


class PaginaRecursosFuente(BaseModel):
    """Listado paginado de la capa json."""

    items: list[RecursoFuente]
    page: int
    size: int
    total: int


class FilaRelacional(BaseModel):
    """Fila de la tabla personaje, con `id`, tipos compuestos y lápida."""

    id: int
    slug: str
    potterdb_id: str | None
    nombre: str
    nombre_original: str | None
    especie: str | None
    genero: str | None
    casa: str | None
    rol: str | None
    descripcion: str | None
    patronus: str | None
    vivo: bool | None
    alias: list[str]
    varita: Varita | None
    varitas: str | None
    ubicacion: Ubicacion | None
    retrato_ref: str | None
    video_ref: str | None
    video_duracion_s: int | None
    import_id: UUID | None
    actualizado_en: datetime
    row_hash: str
    borrado_en: datetime | None
    campos_editados: list[CampoEditado]


class PaginaFilas(BaseModel):
    """Listado paginado de la capa relational, por slug."""

    items: list[FilaRelacional]
    page: int
    size: int
    total: int
