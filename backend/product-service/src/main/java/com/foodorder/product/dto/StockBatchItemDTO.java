package com.foodorder.product.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;

/**
 * One dish quantity in a normal-order stock command.
 *
 * <p>The order service normally sends one item per dish.  The product service
 * still normalizes duplicate dish ids defensively so a retried or older caller
 * cannot accidentally create two idempotency facts for the same dish.</p>
 */
@Getter
@Setter
public class StockBatchItemDTO {
    @NotNull(message = "dishId must not be null")
    @Positive(message = "dishId must be positive")
    private Long dishId;

    @NotNull(message = "quantity must not be null")
    @Positive(message = "quantity must be positive")
    private Integer quantity;
}
