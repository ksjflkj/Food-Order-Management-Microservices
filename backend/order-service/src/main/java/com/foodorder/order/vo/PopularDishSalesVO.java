package com.foodorder.order.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.Instant;
import java.util.List;

public record PopularDishSalesVO(@JsonFormat(shape = JsonFormat.Shape.STRING) Instant windowStart,
                                 @JsonFormat(shape = JsonFormat.Shape.STRING) Instant windowEnd,
                                 List<Item> items, boolean hasMore) {
    public record Item(Long merchantId, Long dishId, Long salesQuantity) { }
}
