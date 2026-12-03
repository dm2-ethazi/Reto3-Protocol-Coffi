"""Ruta pública /health: versión de la API y estado de cada capa, sin pedir token."""

from fastapi import APIRouter, Request

from app.api.deps import get_app_settings, get_xml_service
from app.models.health import HealthResponse
from app.services.health import build_health

router = APIRouter(tags=["salud"])


@router.get(
    "/health",
    response_model=HealthResponse,
    summary="Estado de la API y de sus capas",
    description="Ruta pública; no requiere token.",
)
def health(request: Request) -> HealthResponse:
    """Devuelve la versión y el estado de cada capa de persistencia."""

    xml = get_xml_service(request)
    return build_health(get_app_settings(request), xml.disponible if xml is not None else None)
