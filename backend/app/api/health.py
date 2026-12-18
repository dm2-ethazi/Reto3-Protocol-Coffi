"""Ruta pública /health: estado global y de cada capa, sin pedir token."""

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
    """Publica el estado de las capas, pero no la versión ni el motivo de un fallo."""

    xml = get_xml_service(request)
    resultado = build_health(get_app_settings(request), xml.disponible if xml is not None else None)
    capas = {
        nombre: capa.model_copy(update={"detalle": None})
        for nombre, capa in resultado.capas.items()
    }
    return resultado.model_copy(update={"version": "", "capas": capas})
