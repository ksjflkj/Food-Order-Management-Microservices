package com.foodorder.merchant.vo;

import java.time.LocalDateTime;

public record MerchantChatMessageVO(Long id, Long conversationId, Long seq, String senderSide,
                                    String requestNo, String body, LocalDateTime createTime) { }
