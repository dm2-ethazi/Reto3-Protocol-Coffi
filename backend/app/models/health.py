"""Modelos de /health: estado global y estado de cada capa de persistencia."""

from typing import Literal

from pydantic import BaseModel, Field


class LayerHealth(BaseModel):
    """Estado de una capa de persistencia."""

    estado: Literal["ok", "degraded", "not_configured", "down"]
    detalle: str | None = None


class HealthResponse(BaseModel):
    """Respuesta de /health."""

    estado: Literal["ok", "degraded"]
    version: str
    capas: dict[str, LayerHealth] = Field(default_factory=dict)
