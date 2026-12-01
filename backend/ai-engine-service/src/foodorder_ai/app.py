from contextlib import asynccontextmanager

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from starlette.exceptions import HTTPException
from starlette.responses import JSONResponse

from foodorder_ai.api import InternalBoundary, error_result, router
from foodorder_ai.config import Settings
from foodorder_ai.engine import Engine
from foodorder_ai.guidance import GuidedProvider
from foodorder_ai.knowledge import RuleIndex
from foodorder_ai.metrics import Metrics
from foodorder_ai.provider import DeepSeekProvider, EngineError, FakeProvider, Provider


def create_app(settings: Settings | None = None, provider: Provider | None = None) -> FastAPI:
    settings = settings or Settings()
    metrics = Metrics(settings)
    index = RuleIndex.bundled() if settings.assistance_mode == "test-guided" else None
    provider = provider or (
        FakeProvider()
        if settings.provider == "fake"
        else DeepSeekProvider(settings, metrics=metrics)
    )
    if index is not None:
        provider = GuidedProvider(provider, index)

    @asynccontextmanager
    async def lifespan(app):
        yield
        await provider.close()

    app = FastAPI(
        title="FoodOrder internal AI engine",
        version="1.0.0",
        lifespan=lifespan,
        docs_url=None,
        redoc_url=None,
        openapi_url=None,
    )
    app.state.engine = Engine(settings, provider, metrics)
    app.state.metrics = metrics
    app.add_middleware(InternalBoundary, token=settings.internal_token.get_secret_value())
    app.include_router(router)

    @app.exception_handler(EngineError)
    async def engine_error(request: Request, exc: EngineError):
        return JSONResponse(error_result(exc.kind, exc.status), exc.status)

    @app.exception_handler(RequestValidationError)
    async def invalid_request(request: Request, exc: RequestValidationError):
        return JSONResponse(error_result("INVALID_REQUEST", 422), 422)

    @app.exception_handler(HTTPException)
    async def http_error(request: Request, exc: HTTPException):
        return JSONResponse(error_result("INVALID_REQUEST", exc.status_code), exc.status_code)

    @app.exception_handler(Exception)
    async def unexpected_error(request: Request, exc: Exception):
        return JSONResponse(error_result("INTERNAL_ERROR", 500), 500)

    return app
