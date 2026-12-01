package com.foodorder.merchant.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PopularDishSnapshotDTO(Long id, Long merchantId, String name, String image, BigDecimal price,
                                     Integer status, Integer stock, List<Sku> skus) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Sku(BigDecimal price, Integer status) { }
}
