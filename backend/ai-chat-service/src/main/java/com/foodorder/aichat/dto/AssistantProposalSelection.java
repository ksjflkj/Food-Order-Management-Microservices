package com.foodorder.aichat.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.foodorder.aichat.config.PythonAiEngineProperties.ProposalStage;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** 本人通过业务选择界面提交的意图；模型文本和历史不能代替这份选择。 */
public record AssistantProposalSelection(
        @NotNull @Pattern(regexp = "[A-Za-z0-9_-]{16,64}") String selectionId,
        @NotNull ProposalStage stage,
        @NotNull JsonNode arguments
) { }
