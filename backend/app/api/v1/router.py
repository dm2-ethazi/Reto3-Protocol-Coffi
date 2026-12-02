from fastapi import APIRouter

from app.api.v1.routes import (
    characters,
    exports,
    imports,
    persistence,
    snapshots,
    sources_xml,
    trace,
)

router = APIRouter()
router.include_router(characters.router)
router.include_router(trace.router)
router.include_router(exports.router)
router.include_router(imports.router)
router.include_router(snapshots.router)
router.include_router(sources_xml.router)
router.include_router(persistence.router)
