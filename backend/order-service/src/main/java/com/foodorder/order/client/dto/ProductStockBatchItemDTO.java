package com.foodorder.order.client.dto;

import lombok.Getter;
import lombok.Setter;

/** Wire representation of one dish quantity in a product stock batch. */
@Getter
@Setter
public class ProductStockBatchItemDTO {
    private Long dishId;
    private Integer quantity;

    public ProductStockBatchItemDTO() {
    }

    public ProductStockBatchItemDTO(Long dishId, Integer quantity) {
        this.dishId = dishId;
        this.quantity = quantity;
    }
}
