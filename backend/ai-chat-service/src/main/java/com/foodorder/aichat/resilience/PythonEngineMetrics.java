package com.foodorder.aichat.resilience;

import com.foodorder.common.exception.BusinessException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** 标签只接受固定枚举；用户、会话、资源编号和异常正文不能进入时序。 */
public final class PythonEngineMetrics {
    private final MeterRegistry registry;
    private final AtomicInteger workers = new AtomicInteger();

    public PythonEngineMetrics(MeterRegistry registry) {
        this.registry = registry;
        Gauge.builder("foodorder.ai.python.workers", workers, AtomicInteger::get).register(registry);
    }

    public void workerStarted() { workers.incrementAndGet(); }
    public void workerEnded() { workers.decrementAndGet(); }

    public void duration(Stage stage, Outcome outcome, long started) {
        Timer.builder("foodorder.ai.python.duration").tag("stage", stage.name().toLowerCase(java.util.Locale.ROOT))
                .tag("outcome", outcome.name().toLowerCase(java.util.Locale.ROOT))
                .minimumExpectedValue(java.time.Duration.ofMillis(1)).maximumExpectedValue(java.time.Duration.ofSeconds(30))
                .publishPercentileHistogram().register(registry)
                .record(System.nanoTime() - started, TimeUnit.NANOSECONDS);
    }

    public void tool(Tool tool, boolean success) {
        Counter.builder("foodorder.ai.python.tools").tag("tool", tool.name().toLowerCase(java.util.Locale.ROOT))
                .tag("outcome", success ? "ok" : "failed").register(registry).increment();
    }

    public void sessionFailure() { registry.counter("foodorder.ai.python.session.failures").increment(); }

    public static Outcome failure(Throwable failure) {
        if (failure instanceof feign.codec.DecodeException) { return Outcome.INVALID_OUTPUT; }
        if (failure instanceof feign.FeignException feign && feign.status() == 429) { return Outcome.OVERLOADED; }
        if (failure instanceof BusinessException business) {
            return switch (business.getCode()) {
                case 400, 413, 422 -> Outcome.INVALID_REQUEST;
                case 403 -> Outcome.FORBIDDEN;
                case 429 -> Outcome.OVERLOADED;
                case 502 -> Outcome.INVALID_OUTPUT;
                case 504 -> Outcome.DEADLINE;
                default -> Outcome.UNAVAILABLE;
            };
        }
        Throwable cause = failure;
        for (int i = 0; i < 8 && cause != null; i++, cause = cause.getCause()) {
            if (cause instanceof java.net.SocketTimeoutException || cause instanceof java.util.concurrent.TimeoutException) {
                return Outcome.DEADLINE;
            }
        }
        return Outcome.UNAVAILABLE;
    }

    public static PythonEngineMetrics noop() { return new PythonEngineMetrics(new SimpleMeterRegistry()); }
    public enum Stage { TURN, STEP }
    public enum Outcome { OK, FORBIDDEN, INVALID_REQUEST, INVALID_OUTPUT, OVERLOADED, DEADLINE, CANCELLED, UNAVAILABLE }
    public enum Tool { SEARCH_MERCHANTS, GET_MERCHANT, SEARCH_DISHES, GET_DISH_DETAIL, GET_USER_ORDERS, GET_ORDER_DETAIL,
        ADD_TO_CART, CREATE_ORDER, SUBMIT_AFTER_SALE_REQUEST }
}
