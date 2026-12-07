"""Dependencias de FastAPI: configuración, conexión por petición y servicios.

Compartir una sola conexión entre la ruta y el repositorio es lo que permite confirmar o
revertir la transacción en la ruta (§4.2.2), en lugar de esconderla dentro del repositorio.
"""

from collections.abc import Iterator
from typing import Annotated, cast

import httpx
from fastapi import Depends, Request

from app.core.config import Settings
from app.core.errors import BaseXUnavailableError, PersistenceIncompleteError
from app.repositories.conexion import Conexion, conectar
from app.repositories.postgres import RepositorioPostgres
from app.services.csv import ServicioCsv
from app.services.importacion import ServicioImportacion
from app.services.media import ServicioMedios
from app.services.normalizador import Normalizador
from app.services.potterdb import EvidenciaCruda, ImportadorPotterDb
from app.services.snapshots import ServicioAnr1
from app.services.trace import TraceService
from app.services.xml import ServicioXml


def get_app_settings(request: Request) -> Settings:
    """Configuración resuelta al crear la aplicación."""

    return cast(Settings, request.app.state.settings)


def get_trace_service(request: Request) -> TraceService:
    """Servicio de traza; los tests pueden sustituirlo en app.state."""

    return cast(TraceService, request.app.state.trace_service)


def get_snapshot_service(request: Request) -> ServicioAnr1:
    """Servicio del snapshot ANR1 v2; los tests pueden sustituirlo en app.state."""

    return cast(ServicioAnr1, request.app.state.snapshot_service)


def get_conexion(request: Request) -> Iterator[Conexion]:
    """Conexión por petición; se cierra siempre, haya error o no.

    Sin `DATABASE_URL` no hay capa relacional y el CSV no puede calcularse: se informa
    con PERSISTENCE_INCOMPLETE en vez de fallar con un 500 de driver.
    """

    dsn = get_app_settings(request).database_url
    if not dsn:
        raise PersistenceIncompleteError("DATABASE_URL no está configurada")
    conexion = conectar(dsn)
    try:
        yield conexion
    finally:
        conexion.close()


def get_conexion_opcional(request: Request) -> Iterator[Conexion | None]:
    """Como `get_conexion`, pero None si no hay PostgreSQL configurado.

    La capa XML funciona sin la relacional; solo pierde el recálculo de `vivo`, que
    verify detecta y reconcile corrige (§4.6).
    """

    dsn = get_app_settings(request).database_url
    if not dsn:
        yield None
        return
    conexion = conectar(dsn)
    try:
        yield conexion
    finally:
        conexion.close()


def get_media_service(
    request: Request,
    conexion: Annotated[Conexion, Depends(get_conexion)],
) -> ServicioMedios:
    """Capa binaria sobre la conexión de la petición: fila y bytes en la misma escritura."""

    return ServicioMedios(get_app_settings(request), RepositorioPostgres(conexion))


def get_csv_service(
    request: Request,
    conexion: Annotated[Conexion, Depends(get_conexion)],
) -> ServicioCsv:
    """Servicio CSV sobre la conexión de la petición (FastAPI la cachea por request)."""

    settings = get_app_settings(request)
    return ServicioCsv(RepositorioPostgres(conexion), media_dir=settings.media_dir)


def get_repositorio(conexion: Annotated[Conexion, Depends(get_conexion)]) -> RepositorioPostgres:
    """Repositorio de personajes sobre la conexión de la petición.

    Comparte la conexión con la ruta para que un POST pueda confirmar o revertir la
    escritura en la misma transacción (§4.2.2).
    """

    return RepositorioPostgres(conexion)


def get_xml_service(request: Request) -> ServicioXml | None:
    """Ficha documental en BaseX; None si la capa XML no está configurada."""

    return cast(ServicioXml | None, request.app.state.xml_service)


def get_xml_service_requerido(request: Request) -> ServicioXml:
    """Las rutas de /sources/xml necesitan BaseX: sin él, 503 BASEX_UNAVAILABLE (§4.7)."""

    servicio = get_xml_service(request)
    if servicio is None:
        raise BaseXUnavailableError("La capa XML no está configurada (falta BASEX_PASSWORD)")
    return servicio


def get_import_service(request: Request) -> ServicioImportacion:
    """Importador de PotterDB con su cliente HTTP y la evidencia cruda de `data/raw`."""

    settings = get_app_settings(request)
    cliente = httpx.Client(
        base_url=settings.potterdb_url,
        timeout=settings.potterdb_timeout_s,
    )
    importador = ImportadorPotterDb(
        cliente,
        EvidenciaCruda(settings.potterdb_dir),
        reintentos=settings.potterdb_reintentos,
        espera_s=settings.potterdb_espera_s,
    )
    return ServicioImportacion(
        importador,
        Normalizador(),
        get_xml_service(request),
        medios=lambda repo: ServicioMedios(settings, repo),
    )
