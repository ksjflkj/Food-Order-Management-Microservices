package com.foodorder.aichat.vo;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ChatMessageVO {
    private String role;
    private String content;
    private LocalDateTime createdAt;

    public ChatMessageVO() {
    }

    public ChatMessageVO(String role, String content, LocalDateTime createdAt) {
        this.role = role;
        this.content = content;
        this.createdAt = createdAt;
    }

}
