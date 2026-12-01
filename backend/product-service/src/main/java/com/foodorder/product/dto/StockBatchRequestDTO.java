package com.foodorder.product.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/**
 * Atomic normal-order stock command.  All entries share the same order id,
 * which is also the idempotency namespace for each {@code (orderId, dishId)}
 * fact in product-service.
 */
@Getter
@Setter
public class StockBatchRequestDTO {
    @NotNull(message = "orderId must not be null")
    @Positive(message = "orderId must be positive")
    private Long orderId;

    @NotEmpty(message = "items must not be empty")
    @Valid
    private List<StockBatchItemDTO> items;
}
