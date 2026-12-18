"""Router de /api/v1: agrupa las rutas de cada área del contrato.

El orden de inclusión no cambia el comportamiento, pero mantiene `/characters` antes que sus
rutas derivadas (`/trace`), que es el orden en el que aparecen en la documentación.
"""

from fastapi import APIRouter

from app.api.v1.routes import (
    auth,
    characters,
    exports,
    imports,
    media,
    persistence,
    snapshots,
    sources_binary,
    sources_layers,
    sources_xml,
    trace,
)

router = APIRouter()
router.include_router(auth.router)
router.include_router(characters.router)
router.include_router(media.router)
router.include_router(sources_binary.router)
router.include_router(trace.router)
router.include_router(exports.router)
router.include_router(imports.router)
router.include_router(snapshots.router)
router.include_router(sources_xml.router)
router.include_router(sources_layers.router)
router.include_router(persistence.router)
