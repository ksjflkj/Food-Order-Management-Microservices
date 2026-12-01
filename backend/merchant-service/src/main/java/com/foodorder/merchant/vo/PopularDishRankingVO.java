package com.foodorder.merchant.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record PopularDishRankingVO(@JsonFormat(shape = JsonFormat.Shape.STRING) Instant windowStart,
                                   @JsonFormat(shape = JsonFormat.Shape.STRING) Instant windowEnd,
                                   List<Item> items) {
    public record Item(Long dishId, Long merchantId, String dishName, String shopName, String image,
                       BigDecimal price, boolean hasSpecs, Long salesQuantity) { }
}
