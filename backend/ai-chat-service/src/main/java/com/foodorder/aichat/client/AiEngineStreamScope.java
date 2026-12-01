package com.foodorder.aichat.client;

import org.apache.hc.client5.http.classic.methods.HttpUriRequestBase;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/** 取消句柄在发请求之前就可见，不能等到响应头到达才获得关闭能力。 */
public final class AiEngineStreamScope {
    private static final ThreadLocal<AiEngineStreamScope> CURRENT = new ThreadLocal<>();
    private final AtomicBoolean cancelled = new AtomicBoolean();
    private final AtomicReference<HttpUriRequestBase> request = new AtomicReference<>();
    private final Consumer<String> output;
    private int characters;

    public AiEngineStreamScope(Consumer<String> output) { this.output = output; }
    public static AiEngineStreamScope current() { return CURRENT.get(); }
    public AutoCloseable bind() {
        if (CURRENT.get() != null) { throw new IllegalStateException("Nested AI stream scope"); }
        check(); CURRENT.set(this);
        return CURRENT::remove;
    }
    public void register(HttpUriRequestBase next) {
        if (!request.compareAndSet(null, next)) { throw new IllegalStateException("AI stream request still active"); }
        if (cancelled.get()) { next.cancel(); check(); }
    }
    public void release(HttpUriRequestBase completed) {
        completed.cancel(); request.compareAndSet(completed, null);
    }
    public void cancel() {
        cancelled.set(true);
        var active = request.get();
        if (active != null) { active.cancel(); }
    }
    public void check() { if (cancelled.get()) { throw new CancellationException("AI stream cancelled"); } }
    public void text(String text) {
        check(); characters += text.length();
        if (characters > 16000) { throw new com.foodorder.common.exception.BusinessException(502, "实验流式回复超过上限"); }
        output.accept(text);
    }
}
