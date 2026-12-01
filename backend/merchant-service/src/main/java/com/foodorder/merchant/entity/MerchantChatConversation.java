package com.foodorder.merchant.entity;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantChatConversation {
    private Long id;
    private Long customerId;
    private Long merchantId;
    private Long merchantOwnerId;
    private String customerReceiverType;
    private String contextKey;
    private Long orderId;
    private String orderNo;
    private Long lastSeq;
    private Long userReadSeq;
    private Long merchantReadSeq;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
