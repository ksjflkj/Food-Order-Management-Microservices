package com.foodorder.aichat.vo;

import lombok.Getter;

@Getter
public class AssistantTurnStreamEventVO {
    private final String type;
    private final String content;
    private final AssistantTurnVO turn;

    private AssistantTurnStreamEventVO(String type, String content, AssistantTurnVO turn) {
        this.type = type;
        this.content = content;
        this.turn = turn;
    }

    public static AssistantTurnStreamEventVO delta(String content) {
        return new AssistantTurnStreamEventVO("delta", content, null);
    }

    public static AssistantTurnStreamEventVO done(AssistantTurnVO turn) {
        return new AssistantTurnStreamEventVO("done", null, turn);
    }

    public static AssistantTurnStreamEventVO error(String message) {
        return new AssistantTurnStreamEventVO("error", message, null);
    }

}
