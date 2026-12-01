package com.foodorder.aichat.client.dto;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

/** 中立 JSON 边界，不携带业务身份、回调、凭据或 Java 类型名。 */
public record AiEngineStepRequest(
        String version, String turnId, String stepId, String promptVersion, String role,
        List<HistoryMessage> history, String content, PageContext pageContext,
        List<ToolDefinition> allowedTools, List<ToolExchange> toolExchanges, Budget budget,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        TaskContext taskContext
) {
    public AiEngineStepRequest(String version, String turnId, String stepId, String promptVersion, String role,
            List<HistoryMessage> history, String content, PageContext pageContext,
            List<ToolDefinition> allowedTools, List<ToolExchange> toolExchanges, Budget budget) {
        this(version, turnId, stepId, promptVersion, role, history, content, pageContext,
                allowedTools, toolExchanges, budget, null);
    }
    public AiEngineStepRequest {
        history = List.copyOf(history);
        allowedTools = List.copyOf(allowedTools);
        toolExchanges = List.copyOf(toolExchanges);
    }
    public record HistoryMessage(String role, String content) { }
    public record PageContext(String orderId, String merchantId) { }
    public record TaskContext(String topic, String subjectId, boolean explicitSelectionRecorded) { }
    public record Budget(long remainingTimeMs, int remainingToolRounds, int remainingToolCalls,
                         int maxOutputTokens) { }
    public record ToolDefinition(String name, String description, JsonNode inputSchema) { }
    public record ToolCall(String callId, String name, JsonNode arguments) { }
    public record ToolResult(String callId, String name, String status, String source, JsonNode data) { }
    public record ToolExchange(List<ToolCall> calls, List<ToolResult> results) { }
}
