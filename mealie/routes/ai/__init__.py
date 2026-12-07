from fastapi import APIRouter

from . import controller_ai

router = APIRouter()
router.include_router(controller_ai.router)
