package com.foodorder.order.client.dto;

public record PickupChatEvidenceDTO(
        Long orderId,
        Long merchantId,
        Long customerId,
        Long conversationId,
        Long messageId,
        boolean permitted) {}
