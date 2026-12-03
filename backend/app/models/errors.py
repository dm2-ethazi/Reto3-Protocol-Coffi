"""Modelo del cuerpo de error común, el que documenta OpenAPI en todas las rutas."""

from pydantic import BaseModel, Field


class ErrorResponse(BaseModel):
    """Forma única de todos los errores de la API."""

    code: str = Field(description="Código estable del catálogo")
    message: str = Field(description="Mensaje para el usuario, sin secretos")
    request_id: str = Field(description="Identificador de la petición")
