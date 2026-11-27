from fastapi import APIRouter

from app.api.v1.routes import snapshots, trace

router = APIRouter()
router.include_router(trace.router)
router.include_router(snapshots.router)
