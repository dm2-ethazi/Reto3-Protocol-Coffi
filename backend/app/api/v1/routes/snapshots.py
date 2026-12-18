"""Rutas de administración de copias ANR1 v2."""

import logging
from datetime import UTC, datetime
from typing import Annotated

from fastapi import APIRouter, BackgroundTasks, Depends, Path, status
from fastapi.responses import FileResponse

from app.api.deps import get_snapshot_service
from app.core.errors import (
    AnuarioError,
    ScopeRequiredError,
    SnapshotInProgressError,
    ValidationFailedError,
)
from app.core.security import ClientIdentity, Scope, get_current_client
from app.models.errors import ErrorResponse
from app.models.snapshot import (
    PATRON_SNAPSHOT_ID,
    EstadoSnapshot,
    ListadoSnapshots,
    ModoSnapshot,
    SnapshotAceptado,
    SnapshotPeticion,
)
from app.services.snapshots import ServicioAnr1, nuevo_id

logger = logging.getLogger("anuario.anr1")


def _exigir_admin(cliente: Annotated[ClientIdentity, Depends(get_current_client)]) -> None:
    """Exige permiso de administración para todas las operaciones de copia."""
    if not cliente.puede(Scope.ADMIN):
        raise ScopeRequiredError(cliente.name, Scope.ADMIN.value)


router = APIRouter(tags=["snapshots"], dependencies=[Depends(_exigir_admin)])
IdSnapshot = Annotated[str, Path(pattern=PATRON_SNAPSHOT_ID)]
Servicio = Annotated[ServicioAnr1, Depends(get_snapshot_service)]


def _ejecutar(servicio: ServicioAnr1, estado: EstadoSnapshot, incluir_medios: bool) -> None:
    """Trabajo de fondo: exporta o restaura y deja el resultado en el estado del snapshot.

    Un error del dominio se guarda con su código; uno inesperado, como INTERNAL_ERROR. En
    ambos casos el estado se registra, para que la consulta posterior no quede «en_curso».
    """

    try:
        if estado.modo == "export":
            resumen = servicio.exportar(estado.snapshot_id, incluir_medios=incluir_medios)
            estado = estado.model_copy(update={"resumen": resumen, "estado": "ok"})
        elif estado.modo == "verify":
            resumen = servicio.verificar(estado.snapshot_id)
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
    summary="Exporta, verifica o restaura el snapshot ANR1 v2",
    description=(
        "export empaqueta CSV por tabla, XML y medios (o sin medios) con CRC32 y sha256; "
        "verify comprueba la integridad; restore verifica el snapshot entero y lo extrae "
        "en data/restored/<id>."
    ),
    responses={
        400: {"model": ErrorResponse, "description": "Falta snapshot_id en verify o restore"},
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
    if peticion.modo != "export":
        if peticion.snapshot_id is None:
            raise ValidationFailedError(f"{peticion.modo} necesita snapshot_id")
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


@router.get("/snapshots")
def listar_snapshots(servicio: Servicio) -> ListadoSnapshots:
    """Lista las exportaciones y sus metadatos de más nueva a más antigua."""
    return ListadoSnapshots(items=servicio.listar())


@router.get("/snapshots/{snapshot_id}")
def consultar_snapshot(
    snapshot_id: IdSnapshot, servicio: Servicio, modo: ModoSnapshot = "export"
) -> EstadoSnapshot:
    """Consulta el estado de una operación para una copia."""
    return servicio.estado(snapshot_id, modo)


@router.get("/snapshots/{snapshot_id}/file", response_class=FileResponse)
def descargar_snapshot(snapshot_id: IdSnapshot, servicio: Servicio) -> FileResponse:
    """Envía la copia publicada por bloques y con su longitud."""
    ruta = servicio.existente(snapshot_id)
    return FileResponse(ruta, media_type="application/octet-stream", filename=ruta.name)
