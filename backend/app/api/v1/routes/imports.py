"""POST /imports/csv: carga el CSV de 23 columnas (contrato §4.3, issue #9).

Modos: `empty` vacía la tabla antes de cargar, `merge` actualiza por slug respetando
`campos_editados` y `dry-run` calcula el informe y revierte la transacción. Si una fila
no valida, no se escribe ninguna: el fichero se valida entero antes de tocar la base.
"""

import logging
from typing import Annotated

from fastapi import APIRouter, Body, Depends, Query, status

from app.api.deps import get_conexion, get_csv_service
from app.core.security import get_current_client
from app.models.csv import InformeCsv, ModoCsv
from app.models.errors import ErrorResponse
from app.repositories.conexion import Conexion
from app.services.csv import ServicioCsv

logger = logging.getLogger("anuario.csv")

router = APIRouter(tags=["imports"], dependencies=[Depends(get_current_client)])


@router.post(
    "/imports/csv",
    status_code=status.HTTP_202_ACCEPTED,
    response_model=InformeCsv,
    summary="Importa personajes desde un CSV de 23 columnas",
    description=(
        "Valida fila a fila y revierte todo si una falla. `merge` respeta las marcas de "
        "campos_editados; `empty` vacía la tabla antes; `dry-run` no confirma nada."
    ),
    responses={
        400: {"model": ErrorResponse, "description": "El CSV no es válido"},
        401: {"model": ErrorResponse, "description": "Token ausente o inválido"},
        409: {
            "model": ErrorResponse,
            "description": "Conflicto de integridad o PostgreSQL sin configurar",
        },
    },
)
def importar_csv(
    cuerpo: Annotated[bytes, Body(media_type="text/csv", description="Fichero CSV")],
    servicio: Annotated[ServicioCsv, Depends(get_csv_service)],
    conexion: Annotated[Conexion, Depends(get_conexion)],
    modo: Annotated[
        ModoCsv,
        Query(description="empty vacía la tabla, merge actualiza y dry-run no escribe"),
    ] = "merge",
) -> InformeCsv:
    """Importa el fichero y decide la transacción según el modo."""

    filas = servicio.leer(cuerpo)
    try:
        informe = servicio.importar(filas, modo=modo)
    except Exception:
        conexion.rollback()
        raise
    if modo == "dry-run":
        conexion.rollback()
    else:
        conexion.commit()

    logger.info(
        "csv_importado",
        extra={
            "import_id": str(informe.import_id),
            "modo": modo,
            "filas": informe.filas,
            "altas": informe.altas,
            "actualizaciones": informe.actualizaciones,
            "sin_cambios": informe.sin_cambios,
        },
    )
    return informe
