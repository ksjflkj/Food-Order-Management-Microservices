package com.foodorder.order.client.dto;

public record ProductPartialStockRestoreDTO(
        Long orderId, Long dishId, Integer quantity, String afterSaleNo, String requestNo) {}
