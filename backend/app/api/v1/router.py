from fastapi import APIRouter

from app.api.v1.routes import characters, exports, imports, snapshots, trace

router = APIRouter()
router.include_router(characters.router)
router.include_router(trace.router)
router.include_router(exports.router)
router.include_router(imports.router)
router.include_router(snapshots.router)
