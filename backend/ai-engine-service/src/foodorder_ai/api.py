import asyncio
import json
import secrets
from contextlib import aclosing

import anyio
from fastapi import APIRouter, Request
from prometheus_client import CONTENT_TYPE_LATEST, generate_latest
from starlette.requests import ClientDisconnect
from starlette.responses import JSONResponse, PlainTextResponse, Response, StreamingResponse

from foodorder_ai.metrics import result_for
from foodorder_ai.provider import EngineError
from foodorder_ai.schemas import ErrorResult, StepRequest, StepResult

router = APIRouter()
MAX_REQUEST_BYTES = 65536


def error_result(kind: str, status: int):
    return ErrorResult(code=status, message="AI engine request failed", error=kind).model_dump()


class InternalBoundary:
    def __init__(self, app, token: str):
        self.app, self.token = app, token.encode("utf-8")

    async def __call__(self, scope, receive, send):
        if scope["type"] != "http" or not scope["path"].startswith("/internal/"):
            return await self.app(scope, receive, send)
        headers = dict(scope["headers"])
        valid = secrets.compare_digest(headers.get(b"x-internal-token", b""), self.token)
        if not valid or headers.get(b"x-internal-caller") != b"ai-chat-service":
            return await JSONResponse(error_result("UNAUTHORIZED", 403), 403)(scope, receive, send)
        content_type = headers.get(b"content-type", b"").split(b";", 1)[0].strip().lower()
        metrics_read = (
            scope["method"] == "GET" and scope["path"] == "/internal/ai-engine/v1/metrics"
        )
        if metrics_read:
            return await self.app(scope, receive, send)
        if content_type != b"application/json":
            return await JSONResponse(error_result("INVALID_REQUEST", 415), 415)(
                scope, receive, send
            )
        # 在 FastAPI/Pydantic 解析 JSON 之前限制原始体积，含 chunked 无 Content-Length 请求。
        body = bytearray()
        try:
            async with asyncio.timeout(5):
                while True:
                    message = await receive()
                    if message["type"] == "http.disconnect":
                        return
                    chunk = message.get("body", b"")
                    if len(body) + len(chunk) > MAX_REQUEST_BYTES:
                        return await JSONResponse(error_result("REQUEST_TOO_LARGE", 413), 413)(
                            scope,
                            receive,
                            send,
                        )
                    body.extend(chunk)
                    if not message.get("more_body", False):
                        break
        except TimeoutError:
            return await JSONResponse(error_result("DEADLINE", 408), 408)(scope, receive, send)
        delivered = False

        async def bounded_receive():
            nonlocal delivered
            if not delivered:
                delivered = True
                return {"type": "http.request", "body": bytes(body), "more_body": False}
            return await receive()

        await self.app(scope, bounded_receive, send)


async def cancel_on_disconnect(request: Request, operation):
    task = asyncio.create_task(operation)
    disconnected = False

    async def watch():
        nonlocal disconnected
        while True:
            # 正文已经解析完；直接等断连消息，避免轮询取消域吞掉外部超时取消。
            message = await request.receive()
            if message["type"] == "http.disconnect":
                disconnected = True
                task.cancel()
                return

    watcher = asyncio.create_task(watch())
    try:
        return await task
    except asyncio.CancelledError:
        if disconnected:
            raise EngineError("CANCELLED", 499) from None
        raise
    finally:
        watcher.cancel()
        task.cancel()
        await asyncio.gather(watcher, task, return_exceptions=True)


@router.get("/health/live")
async def health():
    return {"status": "UP"}


@router.get("/internal/ai-engine/v1/metrics", response_class=PlainTextResponse)
async def metrics(request: Request):
    return Response(
        generate_latest(request.app.state.metrics.registry),
        headers={
            "Content-Type": CONTENT_TYPE_LATEST,
            "Cache-Control": "no-store",
        },
    )


@router.post("/internal/ai-engine/v1/steps", response_model=StepResult)
async def step(payload: StepRequest, request: Request):
    engine = request.app.state.engine
    span = engine.metrics.span("sync", request.headers)
    acquired = False
    try:
        engine.validate_context(payload)
        engine.acquire()
        acquired = True
        async with asyncio.timeout(engine.timeout_seconds(payload)):
            response = await cancel_on_disconnect(request, engine.complete(payload))
        return StepResult(data=response)
    except TimeoutError:
        span.result = "deadline"
        raise EngineError("DEADLINE", 504) from None
    except EngineError as exc:
        span.result = result_for(exc)
        raise
    except asyncio.CancelledError:
        span.result = "cancelled"
        raise
    except Exception:
        span.result = "internal_error"
        raise EngineError("INTERNAL_ERROR", 500) from None
    finally:
        if acquired:
            engine.release()
        span.finish()


def sse(kind: str, data: dict) -> bytes:
    return f"event: {kind}\ndata: {json.dumps(data, ensure_ascii=False)}\n\n".encode()


class ManagedStreamResponse(StreamingResponse):
    def __init__(self, content, engine, timeout, span=None):
        super().__init__(
            content,
            media_type="text/event-stream",
            headers={
                "Cache-Control": "no-store",
                "X-Accel-Buffering": "no",
            },
        )
        self.engine, self.timeout = engine, timeout
        self.span = span

    async def __call__(self, scope, receive, send):
        try:
            # 总时限也覆盖阻塞的 ASGI send；生成器是拉取式，不建无界发送队列。
            async with asyncio.timeout(self.timeout):
                await super().__call__(scope, receive, send)
        except TimeoutError:
            if self.span:
                self.span.result = "deadline"
        except (ClientDisconnect, OSError):
            if self.span:
                self.span.result = "cancelled"
        except asyncio.CancelledError:
            if self.span:
                self.span.result = "cancelled"
            raise
        finally:
            try:
                with anyio.CancelScope(shield=True):
                    await self.body_iterator.aclose()
            finally:
                self.engine.release()
                if self.span:
                    # ASGI 2.0 的断连 task group 可正常返回，甚至尚未启动正文生成器。
                    if self.span.result == "ok" and not self.span.completed:
                        self.span.result = "cancelled"
                    self.span.finish()


@router.post(
    "/internal/ai-engine/v1/steps/stream",
    response_class=StreamingResponse,
    responses={200: {"content": {"text/event-stream": {"schema": {"type": "string"}}}}},
)
async def stream_step(payload: StepRequest, request: Request):
    engine = request.app.state.engine
    span = engine.metrics.span("stream", request.headers)
    try:
        engine.validate_context(payload)
        engine.acquire()
    except EngineError as exc:
        span.result = result_for(exc)
        span.finish()
        raise

    async def events():
        try:
            async with aclosing(engine.events(payload)) as source:
                async for kind, data in source:
                    if kind == "step_completed":
                        span.completed = True
                    yield sse(kind, data)
        except EngineError as exc:
            span.result = result_for(exc)
            yield sse("error", error_result(exc.kind, exc.status))
        except asyncio.CancelledError:
            span.result = "cancelled"
            raise
        except GeneratorExit:
            if span.result == "ok":
                span.result = "cancelled"
            raise
        except Exception:
            span.result = "internal_error"
            yield sse("error", error_result("INTERNAL_ERROR", 500))

    return ManagedStreamResponse(events(), engine, engine.timeout_seconds(payload), span)
