package com.foodorder.merchant.vo;

/** 只返回关联核验事实，不跨服务返回聊天正文或联系方式。 */
public record PickupChatEvidenceVO(
        Long orderId,
        Long merchantId,
        Long customerId,
        Long conversationId,
        Long messageId,
        boolean permitted) {}
