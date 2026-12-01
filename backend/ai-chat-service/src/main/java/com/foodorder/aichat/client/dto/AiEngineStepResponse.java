package com.foodorder.aichat.client.dto;

import java.util.List;

public record AiEngineStepResponse(String version, String turnId, String stepId, String type,
                                   String content, List<AiEngineStepRequest.ToolCall> calls) { }
