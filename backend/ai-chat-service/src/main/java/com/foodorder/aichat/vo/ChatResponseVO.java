package com.foodorder.aichat.vo;

import java.util.List;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ChatResponseVO {
    private String content;
    private Integer messageCount;
    private List<ChatMessageVO> history;

}
