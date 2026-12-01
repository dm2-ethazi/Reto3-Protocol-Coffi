"""GET /exports/csv/characters: CSV de 23 columnas calculado en streaming (contrato §4.3, #9).

La descarga es la evidencia: no queda fichero en disco ni caché, y el nombre del
adjunto lleva la fecha del día, como fija el contrato.
"""

from datetime import UTC, datetime
from typing import Annotated

from fastapi import APIRouter, Depends
from fastapi.responses import StreamingResponse

from app.api.deps import get_csv_service
from app.core.security import get_current_client
from app.models.errors import ErrorResponse
from app.services.csv import ServicioCsv

router = APIRouter(tags=["exports"], dependencies=[Depends(get_current_client)])


@router.get(
    "/exports/csv/characters",
    response_class=StreamingResponse,
    summary="Exporta los personajes en CSV de 23 columnas",
    description=(
        "Proyecta la tabla personaje desde PostgreSQL en streaming: UTF-8 sin BOM, "
        "RFC 4180, coma, JSON para arrays y tipos compuestos y \\N para NULL."
    ),
    responses={
        200: {"content": {"text/csv": {}}, "description": "CSV adjunto"},
        401: {"model": ErrorResponse, "description": "Token ausente o inválido"},
        409: {"model": ErrorResponse, "description": "PostgreSQL no está configurado"},
    },
)
def exportar_personajes(
    servicio: Annotated[ServicioCsv, Depends(get_csv_service)],
) -> StreamingResponse:
    """Devuelve el flujo con `Content-Disposition: attachment`."""

    nombre = f"anuario-{datetime.now(UTC).date().isoformat()}.csv"
    return StreamingResponse(
        servicio.exportar(),
        media_type="text/csv; charset=utf-8",
        headers={"Content-Disposition": f'attachment; filename="{nombre}"'},
    )
