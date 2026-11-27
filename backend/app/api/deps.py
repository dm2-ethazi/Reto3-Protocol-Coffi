from typing import cast

from fastapi import Request

from app.core.config import Settings
from app.services.snapshots import ServicioAnr1
from app.services.trace import TraceService


def get_app_settings(request: Request) -> Settings:
    """Configuración resuelta al crear la aplicación."""

    return cast(Settings, request.app.state.settings)


def get_trace_service(request: Request) -> TraceService:
    """Servicio de traza; los tests pueden sustituirlo en app.state."""

    return cast(TraceService, request.app.state.trace_service)


def get_snapshot_service(request: Request) -> ServicioAnr1:
    """Servicio del snapshot ANR1 v2; los tests pueden sustituirlo en app.state."""

    return cast(ServicioAnr1, request.app.state.snapshot_service)
