package com.foodorder.aichat.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.aichat.client.dto.AiEngineStepResponse;
import com.foodorder.common.exception.BusinessException;
import feign.Response;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;

/** 在 Feign 调用内部消费有界 SSE，隔离舱和熔断统计覆盖到正文完成。 */
final class AiEngineSseDecoder {
    static AiEngineStepResponse decode(Response response, ObjectMapper mapper) throws IOException {
        var scope = AiEngineStreamScope.current();
        if (scope == null || response.body() == null) { throw invalid(); }
        boolean eventStream = response.headers().entrySet().stream().anyMatch(entry ->
                entry.getKey().equalsIgnoreCase("Content-Type") && entry.getValue().stream()
                        .anyMatch(value -> value.toLowerCase(java.util.Locale.ROOT).startsWith("text/event-stream")));
        if (!eventStream) { throw invalid(); }
        AiEngineStepResponse completed = null;
        String kind = "";
        StringBuilder data = new StringBuilder();
        int total = 0;
        try (var input = new BufferedInputStream(response.body().asInputStream())) {
            while (true) {
                scope.check();
                var bytes = new ByteArrayOutputStream();
                int next;
                while ((next = input.read()) != -1 && next != '\n') {
                    if (++total > 262144 || bytes.size() >= 32768) { throw invalid(); }
                    bytes.write(next);
                }
                if (++total > 262144) { throw invalid(); }
                if (next == -1 && bytes.size() == 0) { break; }
                String line = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes.toByteArray())).toString();
                if (line.endsWith("\r")) { line = line.substring(0, line.length()-1); }
                if (line.isEmpty()) {
                    if (data.isEmpty() && kind.isEmpty()) { continue; }
                    if (completed != null || data.isEmpty()) { throw invalid(); }
                    var payload = mapper.readTree(data.toString());
                    if ("text_delta".equals(kind)) {
                        var fields = new java.util.HashSet<String>(); payload.fieldNames().forEachRemaining(fields::add);
                        if (!fields.equals(Set.of("text")) || !payload.path("text").isTextual()) { throw invalid(); }
                        scope.text(payload.path("text").textValue());
                    } else if ("step_completed".equals(kind)) {
                        var envelope = mapper.createObjectNode().put("code",200).put("message","success");
                        envelope.set("data",payload);
                        completed = AiEngineFeignConfiguration.decode(envelope);
                    } else if ("error".equals(kind)) {
                        int code = payload.path("code").asInt(503);
                        if (code == 429) { throw new feign.FeignException.TooManyRequests("AI engine overloaded", response.request(), new byte[0], Map.of()); }
                        throw new BusinessException(code==504?504:code==502?502:503,"实验流式助手暂不可用，请稍后重试");
                    } else { throw invalid(); }
                    kind=""; data.setLength(0);
                } else if (line.startsWith(":")) {
                    // 心跳不延长本轮总时限，也不生成用户文本。
                } else if (line.startsWith("event: ") && kind.isEmpty()) {
                    kind=line.substring(7);
                } else if (line.startsWith("data: ")) {
                    if (!data.isEmpty()) { data.append('\n'); }
                    data.append(line.substring(6));
                    if (data.length()>32768) { throw invalid(); }
                } else { throw invalid(); }
                if (next == -1) { break; }
            }
        }
        if (completed==null || !data.isEmpty() || !kind.isEmpty()) { throw invalid(); }
        return completed;
    }
    private static IOException invalid() { return new IOException("Invalid AI engine event stream"); }
}
