package com.foodorder.merchant.vo;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class MerchantChatConversationVO {
    private Long id;
    private Long merchantId;
    private String shopName;
    private Long orderId;
    private String orderNo;
    private Long lastSeq;
    private Long userReadSeq;
    private Long merchantReadSeq;
    private String actorSide;
    private long unreadCount;
    private boolean sendAllowed;
    private LocalDateTime updateTime;
}
