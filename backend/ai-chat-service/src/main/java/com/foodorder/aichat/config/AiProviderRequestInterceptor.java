package com.foodorder.aichat.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.Interceptor;
import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okio.Buffer;
import okio.BufferedSink;
import org.springframework.ai.retry.autoconfigure.SpringAiRetryProperties;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

/** Enforces the configured budgets on SDK HTTP requests, before any tool execution. */
final class AiProviderRequestInterceptor implements Interceptor {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final AiProviderHttpProperties http;
    private final SpringAiRetryProperties retry;

    AiProviderRequestInterceptor(AiProviderHttpProperties http, SpringAiRetryProperties retry) {
        this.http = http;
        this.retry = retry;
    }

    @Override
    public Response intercept(Chain chain) throws IOException {
        Request original = chain.request();
        if (!original.url().encodedPath().endsWith("/chat/completions") || original.body() == null) {
            return chain.proceed(original);
        }
        byte[] payload;
        try (Buffer buffer = new Buffer()) {
            original.body().writeTo(buffer);
            payload = buffer.readByteArray();
        }
        boolean stream = JSON.readTree(payload).path("stream").asBoolean(false);
        Duration readTimeout = stream ? http.getReadTimeout() : http.getSyncReadTimeout();
        // OpenAI's per-request options override the client builder. Apply the
        // operation's transport budgets after those overrides, on the real chain.
        Chain bounded = chain.withConnectTimeout(Math.toIntExact(http.getConnectTimeout().toMillis()), TimeUnit.MILLISECONDS)
                .withReadTimeout(Math.toIntExact(readTimeout.toMillis()), TimeUnit.MILLISECONDS);
        Request request = original.newBuilder().method(original.method(), new RequestBody() {
            @Override
            public MediaType contentType() {
                return original.body().contentType();
            }

            @Override
            public long contentLength() {
                return payload.length;
            }

            @Override
            public boolean isOneShot() {
                // Disable OkHttp's hidden 408/503 retries. Only the bounded loop
                // below may resend this already serialized provider request.
                return true;
            }

            @Override
            public void writeTo(BufferedSink sink) throws IOException {
                sink.write(payload);
            }
        }).build();
        int maxAttempts = retry == null ? 1 : retry.getMaxAttempts();
        Duration backoff = retry == null ? Duration.ZERO : retry.getBackoff().getInitialInterval();
        for (int attempt = 1; ; attempt++) {
            if (chain.call().isCanceled() || Thread.currentThread().isInterrupted()) {
                throw new InterruptedIOException("AI provider request cancelled");
            }
            Response response = bounded.proceed(request);
            if (attempt >= maxAttempts || !retryable(response.code())) {
                return response;
            }
            response.close();
            try {
                Thread.sleep(backoff);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new InterruptedIOException("AI provider retry cancelled");
            }
            Duration next = backoff.multipliedBy(retry.getBackoff().getMultiplier());
            backoff = next.compareTo(retry.getBackoff().getMaxInterval()) > 0
                    ? retry.getBackoff().getMaxInterval() : next;
        }
    }

    private boolean retryable(int status) {
        return retry != null && status >= 400 && status < 600 && !retry.getExcludeOnHttpCodes().contains(status)
                && (status >= 500 || retry.isOnClientErrors() || retry.getOnHttpCodes().contains(status));
    }
}
