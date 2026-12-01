"""进程内、固定标签指标；正文、身份和异常文本不进入指标或普通日志。"""

import logging
import re
import time
import uuid

from prometheus_client import CollectorRegistry, Counter, Gauge, Histogram

LATENCY_BUCKETS = (0.005, 0.01, 0.025, 0.05, 0.1, 0.25, 0.5, 1, 2.5, 5, 10, 20, 25, 30)


def trace_id(headers):
    value = headers.get("x-request-id", "")
    return value if re.fullmatch(r"[A-Za-z0-9-]{1,64}", value) else str(uuid.uuid4())


def result_for(exc):
    kind = getattr(exc, "kind", "")
    return {
        "DEADLINE": "deadline",
        "OVERLOADED": "overloaded",
        "CANCELLED": "cancelled",
        "INVALID_REQUEST": "invalid_request",
        "INVALID_OUTPUT": "invalid_output",
        "PROVIDER_UNAVAILABLE": "provider_unavailable",
    }.get(kind, "internal_error")


class Metrics:
    def __init__(self, settings):
        self.registry = CollectorRegistry()
        self.steps = Histogram(
            "foodorder_ai_step_seconds",
            "Sync inference duration or stream response lifetime",
            ["operation", "result"],
            registry=self.registry,
            buckets=LATENCY_BUCKETS,
        )
        self.active = Gauge(
            "foodorder_ai_active", "Acquired inference permits", registry=self.registry
        )
        self.suggestions = Counter(
            "foodorder_ai_tool_suggestions",
            "Validated read tool suggestions, not executions",
            registry=self.registry,
        )
        self.provider = Histogram(
            "foodorder_ai_provider_seconds",
            "SDK inference including bounded retries",
            ["result"],
            registry=self.registry,
            buckets=LATENCY_BUCKETS,
        )
        self.attempts = Counter(
            "foodorder_ai_provider_attempts",
            "SDK HTTP attempts",
            ["result"],
            registry=self.registry,
        )
        self.first_text = Histogram(
            "foodorder_ai_provider_first_text_seconds",
            "First nonempty SDK text, not public sync TTFT",
            registry=self.registry,
            buckets=LATENCY_BUCKETS,
        )
        self.usage = Counter(
            "foodorder_ai_usage_observations",
            "Terminal SDK usage present or missing",
            ["status"],
            registry=self.registry,
        )
        self.tokens = Counter(
            "foodorder_ai_tokens",
            "Provider reported tokens only",
            ["direction"],
            registry=self.registry,
        )
        self.cost = Counter(
            "foodorder_ai_estimated_cost",
            "Configured uncached input/output estimate; not billing",
            ["currency"],
            registry=self.registry,
        )
        configured = (
            settings.input_cost_per_million is not None
            and settings.output_cost_per_million is not None
        )
        Gauge(
            "foodorder_ai_cost_configured", "Both local rates supplied", registry=self.registry
        ).set(int(configured))
        self.settings = settings

    def record_usage(self, usage):
        valid = usage is not None and all(
            type(value) is int and 0 <= value <= 1_000_000_000
            for value in (usage.prompt_tokens, usage.completion_tokens)
        )
        self.usage.labels("reported" if valid else "missing").inc()
        if not valid:
            return
        self.tokens.labels("input").inc(usage.prompt_tokens)
        self.tokens.labels("output").inc(usage.completion_tokens)
        rates = self.settings.input_cost_per_million, self.settings.output_cost_per_million
        if all(rate is not None for rate in rates):
            estimate = (
                usage.prompt_tokens * rates[0] + usage.completion_tokens * rates[1]
            ) / 1_000_000
            self.cost.labels(self.settings.cost_currency).inc(float(estimate))

    def span(self, operation, headers):
        return StepSpan(self, operation, trace_id(headers))


class StepSpan:
    def __init__(self, metrics, operation, trace):
        self.metrics, self.operation, self.trace = metrics, operation, trace
        self.started, self.result, self.finished = time.monotonic(), "ok", False
        self.completed = False

    def finish(self):
        if self.finished:
            return
        self.finished = True
        elapsed = time.monotonic() - self.started
        self.metrics.steps.labels(self.operation, self.result).observe(elapsed)
        logging.getLogger("uvicorn.error").info(
            "ai_step traceId=%s operation=%s result=%s durationMs=%.1f",
            self.trace,
            self.operation,
            self.result,
            elapsed * 1000,
        )
