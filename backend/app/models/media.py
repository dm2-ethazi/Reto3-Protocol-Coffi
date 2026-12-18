"""Modelos de retratos, vídeos y subidas por trozos."""

from datetime import datetime
from typing import Literal

from pydantic import BaseModel, Field

from app.models.personaje import SLUG_PATTERN, Ubicacion

TipoMedio = Literal["retrato", "video"]


class ResultadoRetrato(BaseModel):
    """Respuesta de PUT /characters/{slug}/portrait (§3)."""

    sha256: str
    ancho: int
    alto: int


class ResultadoVideo(BaseModel):
    """Respuesta de PUT /characters/{slug}/video (§3)."""

    duracion_s: int
    sha256: str


class ResultadoUbicacion(BaseModel):
    """Respuesta de PUT /characters/{slug}/location (§3)."""

    ubicacion: Ubicacion


class Medio(BaseModel):
    """Fila de `medio`: los metadatos; los bytes están en data/media."""

    slug: str
    tipo: TipoMedio
    mime: str | None
    bytes: int | None
    sha256: str | None
    ancho: int | None
    alto: int | None
    duracion_s: int | None
    origen: str | None
    ruta: str | None
    poster: str | None
    codec: str | None
    bitrate: int | None
    actualizado_en: datetime


class NuevaSubida(BaseModel):
    """POST /uploads: abre una sesión reanudable de 5 MB por trozo (§4.7)."""

    slug: str = Field(min_length=1, max_length=120, pattern=SLUG_PATTERN)
    tipo: TipoMedio = "video"
    bytes_total: int | None = Field(default=None, ge=0)
    origen: Literal["camara", "galeria"] | None = None


class SesionSubida(BaseModel):
    """201 de POST /uploads."""

    subida_id: str
    chunk_size: int


class EstadoSubida(BaseModel):
    """Qué lleva recibido una sesión; permite reanudar sin repetir trozos."""

    subida_id: str
    recibido: int
    total: int | None


class TrozoSubido(EstadoSubida):
    """Respuesta de cada PUT /uploads/{subida_id}."""

    completo: bool


class CierreSubida(BaseModel):
    """PUT /characters/{slug}/video con la sesión ya completa."""

    subida_id: str
