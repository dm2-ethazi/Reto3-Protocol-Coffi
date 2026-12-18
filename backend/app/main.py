"""Fábrica de la aplicación: cablea configuración, servicios, middleware y routers.

`create_app` permite inyectar una configuración distinta en las pruebas sin tocar el
proceso; `app` es la instancia que arranca uvicorn.
"""

import logging
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager
from typing import cast

from fastapi import FastAPI
from starlette.concurrency import run_in_threadpool

from app.api.health import router as health_router
from app.api.v1.router import router as v1_router
from app.core.config import Settings, get_settings
from app.core.defensas import BodyLimitMiddleware, RateLimitMiddleware
from app.core.errors import register_exception_handlers
from app.core.logging import configure_logging
from app.core.middleware import RequestContextMiddleware
from app.repositories.basex import crear_repositorio_basex
from app.repositories.conexion import conectar
from app.repositories.postgres import RepositorioPostgres
from app.repositories.probes import PostgresProbe
from app.services.persistencia import crear_servicio_persistencia
from app.services.snapshots import FuenteSnapshot, crear_servicio_anr1
from app.services.trace import LayerProbe, default_trace_service
from app.services.xml import FuenteBaseX, ServicioXml

logger = logging.getLogger("anuario.startup")


@asynccontextmanager
async def lifespan(app: FastAPI) -> AsyncIterator[None]:
    """Registra el arranque con versión, entorno y capas disponibles."""

    settings = cast(Settings, app.state.settings)
    logger.info(
        "api_startup",
        extra={
            "version": settings.app_version,
            "environment": settings.environment,
            "capas": ["json", "csv", "xml", "binary", "relational"],
        },
    )
    await run_in_threadpool(_cerrar_colgadas, app)
    yield


def _cerrar_colgadas(app: FastAPI) -> None:
    """Cierra lo que un reinicio dejó a medias, sin tumbar el arranque si falla.

    Las ejecuciones de mantenimiento quedan en `en_curso` en su JSON y las importaciones
    en su fila; en ambos casos se marcan `error` con el código INTERRUPTED. En la
    importación además libera el índice único que da el 409 de «importación en curso».
    """

    settings = cast(Settings, app.state.settings)
    try:
        app.state.persistence_service.abandonar_colgadas()
    except Exception:
        logger.exception("persistencia_limpieza_fallida")
    if not settings.database_url:
        return
    try:
        conexion = conectar(settings.database_url)
    except Exception:
        logger.exception("importaciones_limpieza_sin_conexion")
        return
    try:
        cerradas = RepositorioPostgres(conexion).abandonar_importaciones_colgadas()
        conexion.commit()
        if cerradas:
            logger.warning("importaciones_colgadas", extra={"cerradas": cerradas})
    except Exception:
        conexion.rollback()
        logger.exception("importaciones_limpieza_fallida")
    finally:
        conexion.close()
    try:
        from app.services.usuarios import (
            ADMIN_INICIAL,
            asegurar_admin_inicial,
            asegurar_admin_protegido,
        )

        if asegurar_admin_inicial(settings):
            logger.warning("usuario_admin_inicial_creado", extra={"usuario": ADMIN_INICIAL})
    except Exception:
        logger.exception("usuario_admin_inicial_fallido")
    try:
        # Después del inicial: crearla antes dejaría la tabla «no vacía» y no habría `admin`.
        resultado = asegurar_admin_protegido(settings)
        logger.info("admin_protegido_asegurado", extra={"resultado": resultado})
    except Exception:
        logger.exception("admin_protegido_fallido")


def create_app(settings: Settings | None = None) -> FastAPI:
    """Fábrica de la aplicación; permite inyectar configuración en tests."""

    resolved = settings or get_settings()
    configure_logging(resolved)

    app = FastAPI(
        title=resolved.app_name,
        version=resolved.app_version,
        description="API del Anuario Digital de Hogwarts",
        openapi_url="/openapi.json",
        docs_url="/docs",
        redoc_url="/redoc",
        lifespan=lifespan,
    )
    app.state.settings = resolved
    basex = crear_repositorio_basex(resolved)
    xml_service = ServicioXml(basex) if basex is not None else None
    otras: list[FuenteSnapshot] = [FuenteBaseX(basex)] if basex is not None else []
    app.state.xml_service = xml_service
    app.state.snapshot_service = crear_servicio_anr1(resolved, otras)
    app.state.persistence_service = crear_servicio_persistencia(
        resolved, basex, app.state.snapshot_service
    )
    sonda_postgres: LayerProbe | None = None
    if resolved.database_url:
        sonda_postgres = PostgresProbe(resolved.database_url, timeout_s=resolved.db_timeout_s)
    app.state.trace_service = default_trace_service(
        anr1=app.state.snapshot_service, basex=xml_service, postgres=sonda_postgres
    )

    # El orden importa: el contexto se añade el último, así que envuelve a los demás y
    # registra también las respuestas 429 y 413.
    app.add_middleware(
        BodyLimitMiddleware,
        limite=resolved.api_max_body_bytes,
        limite_media=resolved.api_max_body_media_bytes,
    )
    app.add_middleware(
        RateLimitMiddleware,
        limite=resolved.api_rate_limit_requests,
        limite_anonimo=resolved.api_rate_limit_anonymous,
        limite_auth=resolved.api_rate_limit_auth_requests,
        ventana_s=resolved.api_rate_limit_window_s,
        confiar_relevo=resolved.api_confiar_relevo,
    )
    app.add_middleware(RequestContextMiddleware)
    register_exception_handlers(app)
    app.include_router(health_router)
    app.include_router(v1_router, prefix="/api/v1")
    return app


app = create_app()
