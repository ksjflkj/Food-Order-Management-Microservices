package com.foodorder.aichat.assistant.tool;

import java.util.List;

public record ActionResult(
        String toolName,
        boolean success,
        String code,
        String message,
        Object data,
        List<AssistantReference> references
) {
    public ActionResult {
        references = references == null ? List.of() : List.copyOf(references);
    }

    public static ActionResult success(
            String toolName,
            Object data,
            List<AssistantReference> references
    ) {
        return new ActionResult(toolName, true, "OK", "查询成功", data, references);
    }

    public static ActionResult success(
            String toolName,
            String message,
            Object data,
            List<AssistantReference> references
    ) {
        return new ActionResult(toolName, true, "OK", message, data, references);
    }

    public static ActionResult failure(String toolName, String code, String message) {
        return new ActionResult(toolName, false, code, message, null, List.of());
    }
}
