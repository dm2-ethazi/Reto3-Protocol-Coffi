"""POST /persistence/run y GET /persistence/run/{run_id} (contrato §3 y §4.6, #15).

Una sola operación con tres modos en vez de tres endpoints con tres contratos. La
respuesta es 202 {run_id, modo}; el trabajo corre en segundo plano y el resultado se
consulta en GET /persistence/run/{run_id} y en el log. Cada run_id deja escrito quién lo
lanzó, cuándo y con qué resultado en data/persistence/<run_id>.json.
"""

import logging
from datetime import UTC, datetime
from typing import Annotated, cast

from fastapi import APIRouter, BackgroundTasks, Depends, Path, Request, status

from app.core.security import ClientIdentity, get_current_client
from app.models.errors import ErrorResponse
from app.models.persistencia import EstadoRun, PeticionPersistencia, RunAceptado
from app.services.persistencia import ServicioPersistencia
from app.services.snapshots import nuevo_id

logger = logging.getLogger("anuario.persistencia")

router = APIRouter(tags=["persistencia"], dependencies=[Depends(get_current_client)])


def get_persistence_service(request: Request) -> ServicioPersistencia:
    """Servicio de mantenimiento; los tests pueden sustituirlo en app.state."""

    return cast(ServicioPersistencia, request.app.state.persistence_service)


Servicio = Annotated[ServicioPersistencia, Depends(get_persistence_service)]


@router.post(
    "/persistence/run",
    status_code=status.HTTP_202_ACCEPTED,
    response_model=RunAceptado,
    summary="Lanza verify, reconcile o rebuild",
    description=(
        "verify compara filas, documentos, ficheros y el último snapshot y solo informa; "
        "reconcile crea el documento mínimo que falta, rellena huellas de medios y recalcula "
        "vivo sin pisar nada; rebuild regenera el snapshot ANR1 con un índice nuevo."
    ),
    responses={
        401: {"model": ErrorResponse, "description": "Token ausente o inválido"},
        409: {
            "model": ErrorResponse,
            "description": "PERSISTENCE_INCOMPLETE: falta PostgreSQL o BaseX para ese modo",
        },
    },
)
def lanzar(
    peticion: PeticionPersistencia,
    tareas: BackgroundTasks,
    servicio: Servicio,
    cliente: Annotated[ClientIdentity, Depends(get_current_client)],
) -> RunAceptado:
    """Deja el estado escrito como `en_curso` y encola el trabajo en segundo plano."""

    # Comprobar antes de aceptar: si falta una capa, el cliente recibe 409 y no un 202 vacío.
    servicio.comprobar(peticion.modo)
    estado = EstadoRun(
        run_id=nuevo_id(),
        modo=peticion.modo,
        estado="en_curso",
        cliente=cliente.name,
        iniciado_en=datetime.now(UTC),
    )
    servicio.guardar_estado(estado)
    logger.info(
        "persistencia_solicitada",
        extra={"run_id": estado.run_id, "modo": estado.modo, "cliente": cliente.name},
    )
    tareas.add_task(servicio.lanzar, estado)
    return RunAceptado(run_id=estado.run_id, modo=estado.modo)


@router.get(
    "/persistence/run/{run_id}",
    response_model=EstadoRun,
    summary="Estado y resultado de una ejecución",
    description="en_curso, ok (con el informe) o error (con el código).",
    responses={
        401: {"model": ErrorResponse, "description": "Token ausente o inválido"},
        404: {"model": ErrorResponse, "description": "No hay ninguna ejecución con ese run_id"},
    },
)
def consultar(
    run_id: Annotated[str, Path(max_length=40, description="Id devuelto por POST")],
    servicio: Servicio,
) -> EstadoRun:
    """Devuelve el estado guardado de esa ejecución o 404 si el run_id no existe."""

    return servicio.estado(run_id)
