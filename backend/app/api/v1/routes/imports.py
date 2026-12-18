"""Importaciones del anuario: CSV de 23 columnas (#9) y PotterDB (#8).

`POST /imports/csv` es síncrona: valida el fichero entero antes de escribir. `POST
/imports` es asíncrona (§3): devuelve `202 {import_id}` y el trabajo corre en segundo
plano con su propia conexión, porque la de la petición se cierra al responder. El estado
se consulta en `GET /imports/{id}`.
"""

import logging
from typing import Annotated
from uuid import UUID, uuid4

from fastapi import APIRouter, BackgroundTasks, Body, Depends, Path, Query, status

from app.api.deps import (
    get_app_settings,
    get_conexion,
    get_csv_service,
    get_import_service,
    get_repositorio,
)
from app.core.config import Settings
from app.core.errors import ImportNotFoundError
from app.core.security import get_current_client
from app.models.csv import InformeCsv, ModoCsv
from app.models.errors import ErrorResponse
from app.models.importacion import (
    ImportacionIniciada,
    InformeImportacion,
    PaginaImportaciones,
)
from app.repositories.conexion import Conexion, conectar
from app.repositories.postgres import RepositorioPostgres
from app.services.csv import ServicioCsv
from app.services.importacion import ServicioImportacion, ejecutar_importacion

logger = logging.getLogger("anuario.csv")

router = APIRouter(tags=["imports"], dependencies=[Depends(get_current_client)])


@router.post(
    "/imports",
    status_code=status.HTTP_202_ACCEPTED,
    response_model=ImportacionIniciada,
    summary="Inicia la importación de PotterDB",
    description=(
        "Devuelve el `import_id` con el que consultar el estado. El trabajo corre en "
        "segundo plano: páginas con su sha256, normalización, upsert por `potterdb_id`."
    ),
    responses={
        401: {"model": ErrorResponse, "description": "Token ausente o inválido"},
        409: {
            "model": ErrorResponse,
            "description": "Importación en curso o PostgreSQL sin configurar",
        },
    },
)
def importar_potterdb(
    tareas: BackgroundTasks,
    servicio: Annotated[ServicioImportacion, Depends(get_import_service)],
    repo: Annotated[RepositorioPostgres, Depends(get_repositorio)],
    conexion: Annotated[Conexion, Depends(get_conexion)],
    settings: Annotated[Settings, Depends(get_app_settings)],
) -> ImportacionIniciada:
    """Registra la importación y la deja corriendo en segundo plano.

    El 409 no lo decide este proceso: `iniciar_importacion` choca con el índice único de
    la fila `en_curso`, así que dos workers o contenedores no pueden importar a la vez.
    """

    import_id = uuid4()
    try:
        repo.iniciar_importacion(import_id)
        conexion.commit()
    except Exception:
        servicio.cerrar()
        conexion.rollback()
        raise

    tareas.add_task(_en_segundo_plano, settings.database_url or "", servicio, import_id)
    logger.info("importacion_iniciada", extra={"import_id": str(import_id)})
    return ImportacionIniciada(import_id=import_id)


@router.get(
    "/imports",
    response_model=PaginaImportaciones,
    summary="Lista las importaciones, la más reciente primero",
    description="Cada elemento es el mismo informe que devuelve GET /imports/{id}.",
    responses={
        401: {"model": ErrorResponse, "description": "Token ausente o inválido"},
        409: {"model": ErrorResponse, "description": "PostgreSQL sin configurar"},
    },
)
def listar_importaciones(
    repo: Annotated[RepositorioPostgres, Depends(get_repositorio)],
    page: Annotated[int, Query(ge=1)] = 1,
    size: Annotated[int, Query(ge=1, le=100)] = 25,
) -> PaginaImportaciones:
    """Listado paginado `{items, page, size, total}` de la tabla `importacion`."""

    return PaginaImportaciones(
        items=repo.importaciones(limite=size, desde=(page - 1) * size),
        page=page,
        size=size,
        total=repo.contar_importaciones(),
    )


@router.get(
    "/imports/{import_id}",
    response_model=InformeImportacion,
    summary="Estado y contadores de una importación",
    description=(
        "Fecha, páginas, altas, actualizaciones, descartes y lápidas de la pasada. Si "
        "falló, `error` lleva el código estable (POTTERDB_UNAVAILABLE, INTERRUPTED…)."
    ),
    responses={
        401: {"model": ErrorResponse, "description": "Token ausente o inválido"},
        404: {"model": ErrorResponse, "description": "No hay una importación con ese id"},
    },
)
def estado_importacion(
    import_id: Annotated[UUID, Path(description="Id devuelto por POST /imports")],
    repo: Annotated[RepositorioPostgres, Depends(get_repositorio)],
) -> InformeImportacion:
    """Lee el informe de la tabla `importacion`; 404 si el id no existe."""

    informe = repo.importacion(import_id)
    if informe is None:
        raise ImportNotFoundError(f"No hay una importación con id {import_id}")
    return informe


def _en_segundo_plano(  # pragma: no cover - necesita PostgreSQL real
    dsn: str,
    servicio: ServicioImportacion,
    import_id: UUID,
) -> None:
    """Trabajo de fondo con su propia conexión: la de la petición ya se cerró."""

    conexion = conectar(dsn)
    try:
        ejecutar_importacion(servicio, RepositorioPostgres(conexion), conexion, import_id)
    except Exception:
        # El informe ya quedó en `error` con su código; aquí solo se registra una vez
        # para que el trabajo de fondo no reviente el ASGI de la petición original.
        logger.exception("importacion_fallida", extra={"import_id": str(import_id)})
    finally:
        conexion.close()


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
