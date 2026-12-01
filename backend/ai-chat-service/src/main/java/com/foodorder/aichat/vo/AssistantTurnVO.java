package com.foodorder.aichat.vo;

import com.foodorder.aichat.assistant.tool.AssistantReference;

import java.util.List;
import lombok.Getter;

@Getter
public class AssistantTurnVO {
    private final String messageId;
    private final String content;
    private final List<AssistantReference> references;
    private final List<AssistantUiResultVO> toolResults;
    private final ActionProposalVO action;

    public AssistantTurnVO(
            String messageId,
            String content,
            List<AssistantReference> references,
            List<AssistantUiResultVO> toolResults,
            ActionProposalVO action
    ) {
        this.messageId = messageId;
        this.content = content;
        this.references = references == null ? List.of() : List.copyOf(references);
        this.toolResults = toolResults == null ? List.of() : List.copyOf(toolResults);
        this.action = action;
    }

}
