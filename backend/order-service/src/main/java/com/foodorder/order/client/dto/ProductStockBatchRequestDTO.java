package com.foodorder.order.client.dto;

import lombok.Getter;
import lombok.Setter;

import java.util.List;

/**
 * Wire request for the atomic product-service stock command.  The order id is
 * intentionally repeated at the command level so every item shares the same
 * idempotency namespace.
 */
@Getter
@Setter
public class ProductStockBatchRequestDTO {
    private Long orderId;
    private List<ProductStockBatchItemDTO> items;

    public ProductStockBatchRequestDTO() {
    }

    public ProductStockBatchRequestDTO(Long orderId, List<ProductStockBatchItemDTO> items) {
        this.orderId = orderId;
        this.items = items;
    }
}
