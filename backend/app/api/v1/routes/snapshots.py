"""POST /snapshots: exporta o restaura el snapshot ANR1 v2 (contrato §3 y §4.5, #14).

El snapshot nunca se descarga por esta ruta: la API pública no sirve el fichero
completo. La respuesta es 202 con el id; el resultado queda en el log y en
data/anr1/<id>.<modo>.json.
"""

import logging
from datetime import UTC, datetime
from typing import Annotated

from fastapi import APIRouter, BackgroundTasks, Depends, status

from app.api.deps import get_snapshot_service
from app.core.errors import AnuarioError, SnapshotInProgressError, ValidationFailedError
from app.core.security import ClientIdentity, get_current_client
from app.models.errors import ErrorResponse
from app.models.snapshot import EstadoSnapshot, SnapshotAceptado, SnapshotPeticion
from app.services.snapshots import ServicioAnr1, nuevo_id

logger = logging.getLogger("anuario.anr1")

router = APIRouter(tags=["snapshots"])


def _ejecutar(servicio: ServicioAnr1, estado: EstadoSnapshot, incluir_medios: bool) -> None:
    """Trabajo de fondo: exporta o restaura y deja el resultado en el estado del snapshot.

    Un error del dominio se guarda con su código; uno inesperado, como INTERNAL_ERROR. En
    ambos casos el estado se registra, para que la consulta posterior no quede «en_curso».
    """

    try:
        if estado.modo == "export":
            resumen = servicio.exportar(estado.snapshot_id, incluir_medios=incluir_medios)
            estado = estado.model_copy(update={"resumen": resumen, "estado": "ok"})
        else:
            restaurado = servicio.restaurar(estado.snapshot_id)
            estado = estado.model_copy(update={"resumen": restaurado, "estado": "ok"})
    except AnuarioError as exc:
        estado = estado.model_copy(update={"estado": "error", "error": exc.code.value})
        logger.warning(
            "anr1_fallo",
            extra={"snapshot_id": estado.snapshot_id, "modo": estado.modo, "code": exc.code},
        )
    except Exception:
        estado = estado.model_copy(update={"estado": "error", "error": "INTERNAL_ERROR"})
        logger.exception(
            "anr1_fallo", extra={"snapshot_id": estado.snapshot_id, "modo": estado.modo}
        )
    estado.terminado_en = datetime.now(UTC)
    servicio.registrar_estado(estado)


@router.post(
    "/snapshots",
    status_code=status.HTTP_202_ACCEPTED,
    response_model=SnapshotAceptado,
    summary="Exporta o restaura el snapshot ANR1 v2",
    description=(
        "export empaqueta CSV por tabla, XML y medios (o sin medios) con CRC32 y sha256; "
        "restore verifica el snapshot entero y lo extrae en data/restored/<id>."
    ),
    responses={
        400: {"model": ErrorResponse, "description": "Falta snapshot_id en restore"},
        401: {"model": ErrorResponse, "description": "Token ausente o inválido"},
        404: {"model": ErrorResponse, "description": "El snapshot no existe"},
        409: {"model": ErrorResponse, "description": "Ya hay un snapshot en curso"},
    },
)
def crear_snapshot(
    peticion: SnapshotPeticion,
    tareas: BackgroundTasks,
    cliente: Annotated[ClientIdentity, Depends(get_current_client)],
    servicio: Annotated[ServicioAnr1, Depends(get_snapshot_service)],
) -> SnapshotAceptado:
    """Valida la petición, registra el estado y lanza el trabajo en segundo plano (202)."""

    if servicio.ocupado():
        raise SnapshotInProgressError()
    # Un snapshot a la vez: el segundo se rechaza con 409 en vez de encolarse.
    if peticion.modo == "restore":
        if peticion.snapshot_id is None:
            raise ValidationFailedError("restore necesita snapshot_id")
        servicio.existente(peticion.snapshot_id)
        snapshot_id = peticion.snapshot_id
    else:
        snapshot_id = nuevo_id()

    estado = EstadoSnapshot(
        snapshot_id=snapshot_id,
        modo=peticion.modo,
        estado="en_curso",
        cliente=cliente.name,
        iniciado_en=datetime.now(UTC),
    )
    servicio.registrar_estado(estado)
    logger.info(
        "anr1_solicitado",
        extra={"snapshot_id": snapshot_id, "modo": peticion.modo, "cliente": cliente.name},
    )
    tareas.add_task(_ejecutar, servicio, estado, peticion.incluir_medios)
    return SnapshotAceptado(snapshot_id=snapshot_id, modo=peticion.modo)
