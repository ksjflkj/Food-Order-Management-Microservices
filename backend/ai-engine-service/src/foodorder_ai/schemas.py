import json
import re
from typing import Annotated, Literal

from jsonschema import Draft202012Validator
from pydantic import BaseModel, ConfigDict, Field, JsonValue, field_validator, model_validator

Identifier = Annotated[str, Field(min_length=1, max_length=64, pattern=r"^[A-Za-z0-9_-]+$")]
ToolName = Annotated[str, Field(min_length=1, max_length=64, pattern=r"^[a-z][a-z0-9_]*$")]
LongId = Annotated[str, Field(pattern=r"^[1-9][0-9]{0,18}$")]


def json_bytes(value) -> int:
    return len(json.dumps(value, ensure_ascii=False, allow_nan=False).encode("utf-8"))


class StrictModel(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True, hide_input_in_errors=True)


class HistoryMessage(StrictModel):
    role: Literal["user", "assistant"]
    content: str = Field(min_length=1, max_length=4000)


class PageContext(StrictModel):
    orderId: LongId | None = None
    merchantId: LongId | None = None

    @field_validator("orderId", "merchantId")
    @classmethod
    def fits_long(cls, value):
        if value is not None and int(value) > 9223372036854775807:
            raise ValueError("ID exceeds signed Long range")
        return value


class Budget(StrictModel):
    remainingTimeMs: int = Field(ge=1, le=300000)
    remainingToolRounds: int = Field(ge=0, le=3)
    remainingToolCalls: int = Field(ge=0, le=6)
    maxOutputTokens: int = Field(default=1024, ge=1, le=1024)


class TaskContext(StrictModel):
    topic: Literal["none", "orders", "dishes", "merchants"]
    subjectId: LongId | None = None
    explicitSelectionRecorded: bool = False

    @field_validator("subjectId")
    @classmethod
    def fits_long(cls, value):
        return PageContext.fits_long(value)

    @model_validator(mode="after")
    def no_untyped_reference(self):
        if self.topic == "none" and self.subjectId is not None:
            raise ValueError("untyped task reference")
        return self


class ToolDefinition(StrictModel):
    name: ToolName
    description: str = Field(min_length=1, max_length=2000)
    inputSchema: dict[str, JsonValue]

    @field_validator("inputSchema")
    @classmethod
    def local_object_schema(cls, schema):
        # 不允许验证器根据不可信 schema 访问网络；第一版只接受内联对象定义。
        def inspect(node, depth=0):
            if depth > 16:
                raise ValueError("tool schema is too deeply nested")
            if isinstance(node, dict):
                if any(key in node for key in ("$ref", "$dynamicRef", "$id")):
                    raise ValueError("schema references are not supported in v1")
                for child in node.values():
                    inspect(child, depth + 1)
            elif isinstance(node, list):
                for child in node:
                    inspect(child, depth + 1)

        inspect(schema)
        if schema.get("type") != "object" or schema.get("additionalProperties") is not False:
            raise ValueError("tool input must be a closed object schema")
        if json_bytes(schema) > 8192:
            raise ValueError("tool schema exceeds budget")
        try:
            Draft202012Validator.check_schema(schema)
        except Exception:
            raise ValueError("invalid tool schema") from None
        return schema


class ToolCall(StrictModel):
    callId: Identifier
    name: ToolName
    arguments: dict[str, JsonValue]

    @field_validator("arguments")
    @classmethod
    def bounded_arguments(cls, value):
        if json_bytes(value) > 4096:
            raise ValueError("tool arguments exceed budget")
        return value


class ToolResult(StrictModel):
    callId: Identifier
    name: ToolName
    status: Literal["ok", "forbidden", "unavailable", "unknown", "not_found", "invalid_arguments"]
    source: ToolName
    data: JsonValue = None

    @model_validator(mode="after")
    def bounded_result(self):
        if self.source != self.name:
            raise ValueError("tool result source must match the called tool")
        if self.status != "ok" and self.data is not None:
            raise ValueError("error results must not carry success data")
        if json_bytes(self.data) > 16384:
            raise ValueError("tool result exceeds budget")
        return self


class ToolExchange(StrictModel):
    calls: list[ToolCall] = Field(min_length=1, max_length=6)
    results: list[ToolResult] = Field(min_length=1, max_length=6)

    @model_validator(mode="after")
    def matched_results(self):
        calls = {call.callId: call.name for call in self.calls}
        results = {result.callId: result.name for result in self.results}
        if len(calls) != len(self.calls) or len(results) != len(self.results) or calls != results:
            raise ValueError("each complete call needs exactly one matching result")
        return self


class StepRequest(StrictModel):
    version: Literal["1"]
    turnId: Identifier
    stepId: Identifier
    promptVersion: Literal["user-v1", "user-proposal-v1"]
    role: Literal["USER"]
    history: list[HistoryMessage] = Field(default_factory=list, max_length=20)
    content: str = Field(min_length=1, max_length=2000)
    pageContext: PageContext = Field(default_factory=PageContext)
    allowedTools: list[ToolDefinition] = Field(default_factory=list, max_length=6)
    toolExchanges: list[ToolExchange] = Field(default_factory=list, max_length=3)
    budget: Budget
    taskContext: TaskContext | None = None

    @model_validator(mode="after")
    def unique_definitions_and_calls(self):
        if not self.content.strip():
            raise ValueError("content cannot be blank")
        names = [tool.name for tool in self.allowedTools]
        ids = [call.callId for exchange in self.toolExchanges for call in exchange.calls]
        if len(names) != len(set(names)) or len(ids) != len(set(ids)) or len(ids) > 6:
            raise ValueError("duplicate tools/call IDs or exceeded call budget")
        if len(self.toolExchanges) + self.budget.remainingToolRounds > 3:
            raise ValueError("tool round budget cannot reset")
        if len(ids) + self.budget.remainingToolCalls > 6:
            raise ValueError("tool call budget cannot reset")
        proposal_tools = {"add_to_cart", "create_order", "submit_after_sale_request"}
        if self.promptVersion == "user-proposal-v1":
            if (
                self.history
                or self.taskContext is not None
                or self.toolExchanges
                or len(self.allowedTools) != 1
                or self.allowedTools[0].name not in proposal_tools
                or self.budget.remainingToolRounds != 1
                or self.budget.remainingToolCalls != 1
            ):
                raise ValueError("proposal requests require one isolated suggestion")
            schema = self.allowedTools[0].inputSchema
            choice = schema.get("const")
            if (
                set(schema) != {"type", "additionalProperties", "const", "properties"}
                or not isinstance(choice, dict)
                or not choice
                or not isinstance(schema.get("properties"), dict)
                or set(schema["properties"]) != set(choice)
                or any(value != {} for value in schema["properties"].values())
                or json_bytes(choice) > 4096
            ):
                raise ValueError("proposal parameters must be a fixed server choice")
            if (
                set(choice) != {"selectionRef"}
                or not isinstance(choice["selectionRef"], str)
                or not re.fullmatch(r"[a-f0-9]{64}", choice["selectionRef"])
            ):
                raise ValueError("proposal inference only receives an opaque selection reference")
        elif any(name in proposal_tools for name in names):
            raise ValueError("read-only prompt cannot receive proposal tools")
        return self


class FinalAnswer(StrictModel):
    type: Literal["final"] = "final"
    content: str = Field(min_length=1, max_length=16000)
    # PY-03 接入真实检索前，不接受模型自行声明的来源。
    citations: list[JsonValue] = Field(default_factory=list, max_length=0)

    @field_validator("content")
    @classmethod
    def nonblank(cls, content):
        if not content.strip():
            raise ValueError("empty final answer")
        return content


class ToolCalls(StrictModel):
    type: Literal["tool_calls"] = "tool_calls"
    calls: list[ToolCall] = Field(min_length=1, max_length=6)


StepOutcome = Annotated[FinalAnswer | ToolCalls, Field(discriminator="type")]


class StepResponse(StrictModel):
    version: Literal["1"] = "1"
    turnId: Identifier
    stepId: Identifier
    outcome: StepOutcome


class StepResult(StrictModel):
    code: Literal[200] = 200
    message: Literal["success"] = "success"
    data: StepResponse


class ErrorResult(StrictModel):
    code: int
    message: str
    data: None = None
    error: Literal[
        "UNAUTHORIZED",
        "INVALID_REQUEST",
        "REQUEST_TOO_LARGE",
        "OVERLOADED",
        "DEADLINE",
        "PROVIDER_UNAVAILABLE",
        "INVALID_OUTPUT",
        "INTERNAL_ERROR",
        "CANCELLED",
    ]


class TextDelta(StrictModel):
    text: str = Field(min_length=1, max_length=16000)


class TextDeltaEvent(StrictModel):
    event: Literal["text_delta"]
    data: TextDelta


class StepCompletedEvent(StrictModel):
    event: Literal["step_completed"]
    data: StepResponse


class StepErrorEvent(StrictModel):
    event: Literal["error"]
    data: ErrorResult


StreamEvent = Annotated[
    TextDeltaEvent | StepCompletedEvent | StepErrorEvent, Field(discriminator="event")
]
