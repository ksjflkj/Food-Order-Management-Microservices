import asyncio
import time
from contextlib import aclosing

from jsonschema import Draft202012Validator, validators

from foodorder_ai.config import Settings
from foodorder_ai.metrics import Metrics
from foodorder_ai.provider import EngineError, Provider, messages_for
from foodorder_ai.schemas import FinalAnswer, StepRequest, StepResponse, ToolCalls, json_bytes

StrictToolValidator = validators.extend(
    Draft202012Validator,
    type_checker=Draft202012Validator.TYPE_CHECKER.redefine(
        "integer", lambda checker, value: isinstance(value, int) and not isinstance(value, bool)
    ),
)


class Engine:
    def __init__(self, settings: Settings, provider: Provider, metrics: Metrics | None = None):
        self.settings = settings
        self.provider = provider
        self.active = 0
        self.metrics = metrics or Metrics(settings)

    def acquire(self):
        # 同一事件循环中检查和增加之间没有 await，不排无界等待队列。
        if self.active >= self.settings.max_concurrent:
            raise EngineError("OVERLOADED", 429)
        self.active += 1
        self.metrics.active.set(self.active)

    def release(self):
        self.active -= 1
        self.metrics.active.set(self.active)

    def timeout_seconds(self, request: StepRequest):
        return min(request.budget.remainingTimeMs, self.settings.step_timeout_ms) / 1000

    def validate_context(self, request: StepRequest):
        # UTF-8 字节数是保守 token 上界；不用不匹配模型的 tokenizer 声称精确计数。
        context = {
            "messages": messages_for(
                request, guided=self.settings.assistance_mode == "test-guided"
            ),
            "tools": [tool.model_dump() for tool in request.allowedTools],
        }
        if json_bytes(context) > 8192:
            raise EngineError("INVALID_REQUEST", 422)

    def validate_outcome(self, request: StepRequest, outcome):
        if isinstance(outcome, ToolCalls):
            if (
                request.budget.remainingToolRounds == 0
                or len(outcome.calls) > request.budget.remainingToolCalls
            ):
                raise EngineError("INVALID_OUTPUT", 502)
            tools = {tool.name: tool for tool in request.allowedTools}
            seen = set()
            previous = {
                call.callId: call for exchange in request.toolExchanges for call in exchange.calls
            }
            for call in outcome.calls:
                if call.callId in seen or call.name not in tools:
                    raise EngineError("INVALID_OUTPUT", 502)
                seen.add(call.callId)
                if call.callId in previous and call != previous[call.callId]:
                    raise EngineError("INVALID_OUTPUT", 502)
                if not StrictToolValidator(tools[call.name].inputSchema).is_valid(call.arguments):
                    raise EngineError("INVALID_OUTPUT", 502)
        elif not isinstance(outcome, FinalAnswer):
            raise EngineError("INVALID_OUTPUT", 502)
        response = StepResponse(turnId=request.turnId, stepId=request.stepId, outcome=outcome)
        if len(response.model_dump_json().encode("utf-8")) > 32768:
            raise EngineError("INVALID_OUTPUT", 502)
        return response

    async def events(self, request: StepRequest):
        deadline = time.monotonic() + self.timeout_seconds(request)
        idle_seconds = self.settings.idle_timeout_ms / 1000
        idle_deadline = time.monotonic() + idle_seconds
        completed, text_bytes = False, 0
        async with aclosing(self.provider.stream(request)) as source:
            while True:
                remaining = min(deadline, idle_deadline) - time.monotonic()
                if remaining <= 0:
                    raise EngineError("DEADLINE", 504)
                try:
                    event = await asyncio.wait_for(
                        anext(source),
                        remaining,
                    )
                except StopAsyncIteration:
                    break
                except TimeoutError:
                    raise EngineError("DEADLINE", 504) from None
                if completed:
                    raise EngineError("INVALID_OUTPUT", 502)
                if isinstance(event, str):
                    text_bytes += len(event.encode("utf-8"))
                    if text_bytes > 32768:
                        raise EngineError("INVALID_OUTPUT", 502)
                    if event:
                        if event.strip():
                            idle_deadline = time.monotonic() + idle_seconds
                        yield "text_delta", {"text": event}
                else:
                    response = self.validate_outcome(request, event)
                    if isinstance(event, ToolCalls):
                        self.metrics.suggestions.inc(len(event.calls))
                    completed = True
                    # 先检查 provider 真正结束，再发唯一完成事件。
            if not completed:
                raise EngineError("INVALID_OUTPUT", 502)
        yield "step_completed", response.model_dump(mode="json")

    async def complete(self, request: StepRequest):
        response = None
        async for kind, data in self.events(request):
            if kind == "step_completed":
                response = StepResponse.model_validate(data)
        return response
