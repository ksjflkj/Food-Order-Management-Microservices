package com.foodorder.merchant.entity;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantChatMessage {
    private Long id;
    private Long conversationId;
    private Long seq;
    private String senderSide;
    private Long senderUserId;
    private String requestNo;
    private String requestDigest;
    private String body;
    private LocalDateTime createTime;
}
