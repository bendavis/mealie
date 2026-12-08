"""Admin routes for interactive in-site ACP provider sign-in."""

from fastapi import HTTPException
from pydantic import BaseModel

from mealie.routes._base import BaseAdminController, controller
from mealie.routes._base.routers import AdminAPIRouter
from mealie.schema.ai.mise_ai import AskAiProvider
from mealie.services.ai.acp_login import acp_login_manager

router = AdminAPIRouter(prefix="/mcp/ask-ai/login")


class AcpLoginStartRequest(BaseModel):
    provider: AskAiProvider


class AcpLoginCodeRequest(BaseModel):
    code: str


class AcpLoginStatusResponse(BaseModel):
    provider: str | None = None
    status: str = "idle"
    url: str | None = None
    device_code: str | None = None
    needs_code: bool = False
    output: str = ""
    error: str | None = None


@controller(router)
class AdminAcpLoginController(BaseAdminController):
    @router.get("", response_model=AcpLoginStatusResponse)
    def get_login_status(self) -> AcpLoginStatusResponse:
        return AcpLoginStatusResponse(**acp_login_manager.status_dict())

    @router.post("/start", response_model=AcpLoginStatusResponse)
    async def start_login(self, payload: AcpLoginStartRequest) -> AcpLoginStatusResponse:
        try:
            data = await acp_login_manager.start(payload.provider)
            return AcpLoginStatusResponse(**data)
        except (ValueError, FileNotFoundError) as exc:
            raise HTTPException(status_code=400, detail=str(exc)) from exc

    @router.post("/code", response_model=AcpLoginStatusResponse)
    async def submit_login_code(self, payload: AcpLoginCodeRequest) -> AcpLoginStatusResponse:
        try:
            data = await acp_login_manager.submit_code(payload.code)
            return AcpLoginStatusResponse(**data)
        except (ValueError, RuntimeError) as exc:
            raise HTTPException(status_code=400, detail=str(exc)) from exc

    @router.delete("", response_model=AcpLoginStatusResponse)
    async def cancel_login(self) -> AcpLoginStatusResponse:
        data = await acp_login_manager.cancel()
        return AcpLoginStatusResponse(**data)
