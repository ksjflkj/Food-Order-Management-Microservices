import asyncio
import json
import time
from collections.abc import AsyncIterator
from contextlib import aclosing
from importlib.resources import files
from typing import Protocol

import anyio
import httpx
from openai import APIConnectionError, APIStatusError, APITimeoutError, AsyncOpenAI

from foodorder_ai.config import Settings
from foodorder_ai.metrics import Metrics, result_for
from foodorder_ai.schemas import FinalAnswer, StepRequest, ToolCall, ToolCalls, json_bytes
from foodorder_ai.tasks import instruction


class EngineError(Exception):
    def __init__(self, kind: str, status: int):
        self.kind = kind
        self.status = status
        super().__init__(kind)


class Provider(Protocol):
    def stream(self, request: StepRequest) -> AsyncIterator[str | FinalAnswer | ToolCalls]: ...
    async def close(self) -> None: ...


def messages_for(request: StepRequest, *, guided: bool = False) -> list[dict]:
    prompt = (
        files("foodorder_ai").joinpath("prompts", f"{request.promptVersion}.txt").read_text("utf-8")
    )
    messages = [{"role": "system", "content": prompt}]
    if guided and request.promptVersion != "user-proposal-v1":
        messages.append({"role": "system", "content": instruction(request)})
    messages.extend(message.model_dump() for message in request.history)
    context = request.pageContext.model_dump(exclude_none=True)
    state = request.taskContext.model_dump() if request.taskContext else None
    messages.append(
        {
            "role": "user",
            "content": json.dumps(
                {
                    "question": request.content,
                    "pageContext": context,
                    **({"taskContext": state} if state else {}),
                },
                ensure_ascii=False,
            ),
        }
    )
    for exchange in request.toolExchanges:
        messages.append(
            {
                "role": "assistant",
                "content": None,
                "tool_calls": [
                    {
                        "id": call.callId,
                        "type": "function",
                        "function": {
                            "name": call.name,
                            "arguments": json.dumps(call.arguments, ensure_ascii=False),
                        },
                    }
                    for call in exchange.calls
                ],
            }
        )
        messages.extend(
            {"role": "tool", "tool_call_id": result.callId, "content": result.model_dump_json()}
            for result in exchange.results
        )
    return messages


class FakeProvider:
    """离线连通性替身，不把规则匹配结果伪装成模型质量评测。"""

    async def stream(self, request: StepRequest):
        if request.promptVersion == "user-proposal-v1":
            # 离线替身只转交受约束的引用，仍由 Java 校验、生成卡片并等待本人确认。
            tool = request.allowedTools[0]
            yield ToolCalls(
                calls=[
                    ToolCall(
                        callId="offline-proposal",
                        name=tool.name,
                        arguments=dict(tool.inputSchema["const"]),
                    )
                ]
            )
            return
        answer = "这是离线模拟回复，尚未调用真实模型或查询业务数据。"
        for chunk in (answer[:12], answer[12:]):
            await asyncio.sleep(0)
            yield chunk
        yield FinalAnswer(content=answer)

    async def close(self):
        pass


class CancellationSafeStream(httpx.AsyncByteStream):
    """SDK 自己的 finally 也会关闭 HTTPX，必须保护最底层的异步关闭。"""

    def __init__(self, body: httpx.AsyncByteStream):
        self.body = body

    async def __aiter__(self):
        async for chunk in self.body:
            yield chunk

    async def aclose(self):
        with anyio.CancelScope(shield=True):
            await self.body.aclose()


class DeepSeekProvider:
    def __init__(
        self, settings: Settings, client: AsyncOpenAI | None = None, metrics: Metrics | None = None
    ):
        self.settings = settings
        self.metrics = metrics or Metrics(settings)
        self.client = client or AsyncOpenAI(
            api_key=settings.model_api_key.get_secret_value(),
            base_url=settings.model_base_url,
            max_retries=0,
            timeout=httpx.Timeout(30, connect=3, pool=1),
            http_client=httpx.AsyncClient(
                limits=httpx.Limits(
                    max_connections=settings.max_concurrent,
                    max_keepalive_connections=settings.max_concurrent,
                ),
                timeout=httpx.Timeout(30, connect=3, pool=1),
                trust_env=False,
            ),
        )
        # SDK 资源是惰性导入；在启动期完成，避免首次请求阻塞事件循环与故障探针。
        self.completions = self.client.chat.completions

    async def stream(self, request: StepRequest):
        started, first_text, result = time.monotonic(), False, "ok"
        try:
            async with aclosing(self._stream(request)) as source:
                async for event in source:
                    if isinstance(event, str) and event.strip() and not first_text:
                        self.metrics.first_text.observe(time.monotonic() - started)
                        first_text = True
                    yield event
        except (asyncio.CancelledError, GeneratorExit):
            result = "cancelled"
            raise
        except EngineError as exc:
            result = result_for(exc)
            raise
        finally:
            self.metrics.provider.labels(result).observe(time.monotonic() - started)

    async def _stream(self, request: StepRequest):
        messages = messages_for(request, guided=self.settings.assistance_mode == "test-guided")
        kwargs = dict(
            model=self.settings.model,
            messages=messages,
            temperature=0.7,
            max_tokens=request.budget.maxOutputTokens,
            stream=True,
            stream_options={"include_usage": True},
        )
        if (
            request.allowedTools
            and request.budget.remainingToolRounds > 0
            and request.budget.remainingToolCalls > 0
        ):
            kwargs["tools"] = [
                {
                    "type": "function",
                    "function": {
                        "name": tool.name,
                        "description": tool.description,
                        "parameters": tool.inputSchema,
                    },
                }
                for tool in request.allowedTools
            ]
        stream, usage = None, None
        try:
            # 只在收到响应流之前有限重试；已经输出的内容不重放。
            for attempt in range(self.settings.max_attempts):
                try:
                    stream = await self.completions.create(**kwargs)
                    self.metrics.attempts.labels("accepted").inc()
                    stream.response.stream = CancellationSafeStream(stream.response.stream)
                    break
                except (APIConnectionError, APIStatusError) as exc:
                    category = "connection_error"
                    if isinstance(exc, APITimeoutError):
                        category = "deadline"
                    elif isinstance(exc, APIStatusError):
                        category = (
                            "rate_limited"
                            if exc.status_code == 429
                            else "upstream_5xx"
                            if exc.status_code >= 500
                            else "upstream_4xx"
                        )
                    self.metrics.attempts.labels(category).inc()
                    retryable = isinstance(exc, APIConnectionError) or exc.status_code in (
                        429,
                        500,
                        502,
                        503,
                        504,
                    )
                    if not retryable or attempt + 1 == self.settings.max_attempts:
                        raise
                    await asyncio.sleep(0.2)
            text, calls, finish = "", {}, None
            async for chunk in stream:
                if chunk.usage is not None:
                    usage = chunk.usage
                if not chunk.choices:
                    continue
                if len(chunk.choices) != 1:
                    raise EngineError("INVALID_OUTPUT", 502)
                choice = chunk.choices[0]
                if finish is not None:
                    raise EngineError("INVALID_OUTPUT", 502)
                if choice.delta.content:
                    text += choice.delta.content
                    if len(text) > 16000 or json_bytes(text) > 32768:
                        raise EngineError("INVALID_OUTPUT", 502)
                    yield choice.delta.content
                for delta in choice.delta.tool_calls or []:
                    if delta.index < 0 or delta.index > 5:
                        raise EngineError("INVALID_OUTPUT", 502)
                    call = calls.setdefault(delta.index, {"id": "", "name": "", "arguments": ""})
                    call["id"] += delta.id or ""
                    if delta.function:
                        call["name"] += delta.function.name or ""
                        call["arguments"] += delta.function.arguments or ""
                    if (
                        len(call["id"]) > 64
                        or len(call["name"]) > 64
                        or len(call["arguments"].encode("utf-8")) > 4096
                    ):
                        raise EngineError("INVALID_OUTPUT", 502)
                if choice.finish_reason is not None:
                    finish = choice.finish_reason
            if finish == "tool_calls" and calls:
                # 半截参数、截断输出或未知终态不能进入工具执行链。
                yield ToolCalls(
                    calls=[
                        ToolCall(
                            callId=call["id"],
                            name=call["name"],
                            arguments=json.loads(call["arguments"]),
                        )
                        for _, call in sorted(calls.items())
                    ]
                )
            elif finish == "stop" and not calls:
                yield FinalAnswer(content=text)
            else:
                raise EngineError("INVALID_OUTPUT", 502)
        except APITimeoutError:
            raise EngineError("DEADLINE", 504) from None
        except (APIConnectionError, APIStatusError):
            raise EngineError("PROVIDER_UNAVAILABLE", 503) from None
        except (ValueError, TypeError):
            raise EngineError("INVALID_OUTPUT", 502) from None
        except EngineError:
            raise
        except Exception:
            # 不让 SDK 的意外异常把原始请求或响应写入 ASGI 异常日志。
            raise EngineError("INTERNAL_ERROR", 500) from None
        finally:
            self.metrics.record_usage(usage)
            if stream is not None:
                # Starlette 断连使用持续取消域；关闭连接不能再次被该取消域打断。
                with anyio.CancelScope(shield=True):
                    await stream.close()

    async def close(self):
        await self.client.close()
