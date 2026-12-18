"""Ruta pública /health: estado global, sin pedir token."""

from fastapi import APIRouter, Request

from app.api.deps import get_app_settings, get_xml_service
from app.models.health import HealthResponse
from app.services.health import build_health

router = APIRouter(tags=["salud"])


@router.get(
    "/health",
    response_model=HealthResponse,
    response_model_exclude={"capas"},
    summary="Estado global de la API",
    description="Ruta pública; no requiere token.",
)
def health(request: Request) -> HealthResponse:
    """Mantiene la clave version por compatibilidad con Unity."""

    xml = get_xml_service(request)
    resultado = build_health(get_app_settings(request), xml.disponible if xml is not None else None)
    return resultado.model_copy(update={"version": ""})
