package com.foodorder.merchant.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PopularDishSalesDTO(Instant windowStart, Instant windowEnd, List<Item> items, boolean hasMore) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Item(Long merchantId, Long dishId, Long salesQuantity) { }
}
