package com.foodorder.aichat.client;

import feign.Client;
import feign.Request;
import feign.Response;
import feign.hc5.ApacheHttp5Client;
import org.apache.hc.client5.http.classic.methods.HttpUriRequestBase;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.protocol.HttpClientContext;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.HttpHost;
import org.apache.hc.core5.http.io.entity.ByteArrayEntity;
import org.apache.hc.core5.io.CloseMode;
import java.io.*;
import java.net.URI;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** 普通 JSON 仍走原客户端；SSE 关闭先中止请求，避免 EntityUtils.consume 等待后续 chunk。 */
public final class AbortableAiEngineClient implements Client {
    private final CloseableHttpClient transport;
    private final Client json;
    public AbortableAiEngineClient(CloseableHttpClient transport) {
        this.transport = transport; this.json = new ApacheHttp5Client(transport);
    }
    @Override
    public Response execute(Request request, Request.Options options) throws IOException {
        if (!URI.create(request.url()).getPath().equals("/internal/ai-engine/v1/steps/stream")) {
            return json.execute(request, options);
        }
        var scope = AiEngineStreamScope.current();
        if (scope == null) { throw new IOException("Missing cancellable AI stream scope"); }
        var outbound = new HttpUriRequestBase(request.httpMethod().name(), URI.create(request.url()));
        outbound.setConfig(RequestConfig.custom()
                .setConnectTimeout(options.connectTimeout(), options.connectTimeoutUnit())
                .setResponseTimeout(options.readTimeout(), options.readTimeoutUnit())
                .setRedirectsEnabled(false).build());
        request.headers().forEach((name, values) -> {
            if (!"Content-Length".equalsIgnoreCase(name)) { values.forEach(value -> outbound.addHeader(name, value)); }
        });
        outbound.setEntity(new ByteArrayEntity(request.body() == null ? new byte[0] : request.body(), ContentType.APPLICATION_JSON));
        scope.register(outbound);
        try {
            var response = transport.execute(HttpHost.create(URI.create(request.url())), outbound, HttpClientContext.create());
            var closed = new AtomicBoolean();
            Runnable abort = () -> {
                if (closed.compareAndSet(false, true)) {
                    scope.release(outbound);
                    response.close(CloseMode.IMMEDIATE);
                }
            };
            Map<String, Collection<String>> headers = new LinkedHashMap<>();
            for (var header : response.getHeaders()) {
                headers.computeIfAbsent(header.getName(), ignored -> new ArrayList<>()).add(header.getValue());
            }
            return Response.builder().request(request).status(response.getCode()).reason(response.getReasonPhrase())
                    .headers(headers).body(new Response.Body() {
                        private InputStream input;
                        @Override public Integer length() { return null; }
                        @Override public boolean isRepeatable() { return false; }
                        @Override public InputStream asInputStream() throws IOException {
                            if (input == null) {
                                input = new FilterInputStream(response.getEntity().getContent()) {
                                    @Override public void close() { abort.run(); }
                                };
                            }
                            return input;
                        }
                        @Override public Reader asReader(Charset charset) throws IOException { return new InputStreamReader(asInputStream(), charset); }
                        @Override public Reader asReader() throws IOException { return asReader(StandardCharsets.UTF_8); }
                        @Override public void close() { abort.run(); }
                    }).build();
        } catch (IOException | RuntimeException failure) {
            scope.release(outbound); throw failure;
        }
    }
}
