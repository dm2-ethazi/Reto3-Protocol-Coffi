"""GET /characters/{slug}/trace: en qué capas está el personaje y con qué huella (§4.8)."""

from typing import Annotated

from fastapi import APIRouter, Depends, Path

from app.api.deps import get_trace_service
from app.core.security import get_current_client
from app.models.errors import ErrorResponse
from app.models.trace import TraceResponse
from app.services.trace import TraceService

SLUG_PATTERN = r"^[a-z0-9]+(?:-[a-z0-9]+)*$"

router = APIRouter(
    tags=["personajes"],
    dependencies=[Depends(get_current_client)],
)


@router.get(
    "/characters/{slug}/trace",
    response_model=TraceResponse,
    summary="Traza de un personaje por capa",
    description=(
        "Devuelve presencia, checksum y tamaño en PostgreSQL, BaseX y ANR1. "
        "Las capas aún no construidas aparecen como ausentes."
    ),
    responses={
        401: {"model": ErrorResponse, "description": "Token ausente o inválido"},
        404: {"model": ErrorResponse, "description": "El personaje no existe"},
    },
)
def character_trace(
    slug: Annotated[
        str,
        Path(
            min_length=1,
            max_length=120,
            pattern=SLUG_PATTERN,
            description="Slug en minúsculas y guiones, por ejemplo harry-potter",
        ),
    ],
    service: Annotated[TraceService, Depends(get_trace_service)],
) -> TraceResponse:
    """Consulta la traza y traduce la ausencia a CHARACTER_NOT_FOUND."""

    return TraceResponse(slug=slug, capas=service.trace(slug))
