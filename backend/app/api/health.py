from fastapi import APIRouter, Request

from app.api.deps import get_app_settings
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

    return build_health(get_app_settings(request))
