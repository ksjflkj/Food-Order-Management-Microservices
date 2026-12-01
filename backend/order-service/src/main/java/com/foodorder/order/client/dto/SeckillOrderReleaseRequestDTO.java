package com.foodorder.order.client.dto;

public record SeckillOrderReleaseRequestDTO(
        Long orderId,
        String releaseNo,
        String reason) {
}
