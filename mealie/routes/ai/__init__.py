from fastapi import APIRouter

from . import controller_ai, controller_jev

router = APIRouter()
router.include_router(controller_ai.router)
router.include_router(controller_jev.router)
