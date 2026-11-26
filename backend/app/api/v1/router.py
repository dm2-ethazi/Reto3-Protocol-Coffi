from fastapi import APIRouter

from app.api.v1.routes import trace

router = APIRouter()
router.include_router(trace.router)
