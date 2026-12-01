package com.foodorder.aichat.client;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.aichat.client.dto.AiEngineStepRequest.ToolCall;
import com.foodorder.aichat.client.dto.AiEngineStepResponse;
import feign.Logger;
import feign.Retryer;
import feign.codec.Decoder;
import feign.codec.Encoder;
import feign.codec.ErrorDecoder;
import com.foodorder.common.exception.BusinessException;
import org.springframework.context.annotation.Bean;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

/** 仅由该 Feign 子上下文装配，不能作为全仓默认解码/重试配置。 */
public class AiEngineFeignConfiguration {
    public static final int MAX_RESPONSE_BYTES = 32768;

    @Bean
    Retryer aiEngineRetryer() { return Retryer.NEVER_RETRY; }

    @Bean
    Logger.Level aiEngineLoggerLevel() { return Logger.Level.NONE; }

    @Bean
    AiEngineFallbackFactory aiEngineFallbackFactory() { return new AiEngineFallbackFactory(); }

    @Bean
    AiEngineStreamFallbackFactory aiEngineStreamFallbackFactory() { return new AiEngineStreamFallbackFactory(); }

    @Bean
    feign.Client aiEngineHttpClient(org.apache.hc.client5.http.impl.classic.CloseableHttpClient transport) {
        return new AbortableAiEngineClient(transport);
    }

    @Bean
    ErrorDecoder aiEngineErrorDecoder() {
        // 默认 Feign ErrorDecoder 会缓存整个错误正文；本边不读取或回显远端错误体。
        return (method, response) -> {
            // common 的业务拒绝统计识别 Feign 4xx；不能先转换成 RuntimeException 而被当作供应商故障。
            if (response.status() == 429) {
                return new feign.FeignException.TooManyRequests("AI engine overloaded", response.request(),
                        new byte[0], java.util.Map.of());
            }
            return new BusinessException(response.status() == 504 ? 504 : response.status() == 502 ? 502 : 503,
                    "实验助手暂不可用，请稍后重试");
        };
    }

    @Bean
    Encoder aiEngineEncoder(ObjectMapper mapper) {
        return (body, bodyType, template) -> {
            try {
                // 显式使用同一 Jackson 版本，避免 Boot 4 默认转换器把 JsonNode 当成普通 Bean。
                template.header("Content-Type", "application/json");
                byte[] bytes = mapper.writeValueAsBytes(body);
                if (bytes.length > 65536) { throw new feign.codec.EncodeException("AI engine request too large"); }
                template.body(bytes, java.nio.charset.StandardCharsets.UTF_8);
            } catch (Exception ex) { throw new feign.codec.EncodeException("Invalid AI engine request"); }
        };
    }

    @Bean
    Decoder aiEngineDecoder(ObjectMapper objectMapper) {
        ObjectMapper strict = objectMapper.copy()
                .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        return (response, type) -> {
            if (java.net.URI.create(response.request().url()).getPath().equals("/internal/ai-engine/v1/steps/stream")) {
                return AiEngineSseDecoder.decode(response, strict);
            }
            // 在 Feign 调用内部消费 JSON，熔断和隔离必须覆盖完整正文读取。
            if (response.body() == null) { throw invalid(); }
            try (var input = response.body().asInputStream()) {
                byte[] bytes = input.readNBytes(MAX_RESPONSE_BYTES + 1);
                if (bytes.length > MAX_RESPONSE_BYTES) { throw invalid(); }
                return decode(strict.readTree(bytes));
            }
        };
    }

    static AiEngineStepResponse decode(JsonNode root) throws IOException {
        fields(root, Set.of("code", "message", "data"));
        if (!root.path("code").isIntegralNumber() || !root.path("code").canConvertToInt() || root.path("code").intValue() != 200
                || !"success".equals(root.path("message").asText())) { throw invalid(); }
        JsonNode data = root.path("data");
        fields(data, Set.of("version", "turnId", "stepId", "outcome"));
        if (!data.path("version").isTextual() || !"1".equals(data.path("version").asText())) { throw invalid(); }
        String turnId = identifier(data.path("turnId"));
        String stepId = identifier(data.path("stepId"));
        JsonNode outcome = data.path("outcome");
        String kind = outcome.path("type").asText();
        if ("final".equals(kind)) {
            fields(outcome, Set.of("type", "content", "citations"));
            JsonNode citations = outcome.path("citations");
            if (!citations.isArray() || !citations.isEmpty() || !outcome.path("content").isTextual()) {
                throw invalid();
            }
            String content = outcome.path("content").textValue();
            if (content.isBlank() || content.length() > 16000) { throw invalid(); }
            return new AiEngineStepResponse("1", turnId, stepId, kind, content, java.util.List.of());
        }
        if (!"tool_calls".equals(kind)) { throw invalid(); }
        fields(outcome, Set.of("type", "calls"));
        JsonNode calls = outcome.path("calls");
        if (!calls.isArray() || calls.isEmpty() || calls.size() > 6) { throw invalid(); }
        var parsed = new ArrayList<ToolCall>();
        var ids = new HashSet<String>();
        for (JsonNode call : calls) {
            fields(call, Set.of("callId", "name", "arguments"));
            String callId = identifier(call.path("callId"));
            JsonNode name = call.path("name");
            JsonNode arguments = call.path("arguments");
            if (!ids.add(callId) || !name.isTextual() || !name.textValue().matches("[a-z][a-z0-9_]{0,63}")
                    || !arguments.isObject() || arguments.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 4096) {
                throw invalid();
            }
            parsed.add(new ToolCall(callId, name.textValue(), arguments));
        }
        return new AiEngineStepResponse("1", turnId, stepId, kind, null, java.util.List.copyOf(parsed));
    }

    private static void fields(JsonNode node, Set<String> expected) throws IOException {
        if (node == null || !node.isObject()) { throw invalid(); }
        var actual = new HashSet<String>();
        node.fieldNames().forEachRemaining(actual::add);
        if (!actual.equals(expected)) { throw invalid(); }
    }

    private static String identifier(JsonNode node) throws IOException {
        if (!node.isTextual() || !node.textValue().matches("[A-Za-z0-9_-]{1,64}")) { throw invalid(); }
        return node.textValue();
    }

    private static IOException invalid() { return new IOException("Invalid AI engine response"); }
}
