package com.foodorder.aichat.vo;

import lombok.Getter;

@Getter
public class AssistantUiResultVO {
    @Getter
    public enum Kind {
        MERCHANT,
        DISH,
        COPILOT
    }

    private final Kind kind;
    private final Object data;

    public AssistantUiResultVO(Kind kind, Object data) {
        this.kind = kind;
        this.data = data;
    }

}
