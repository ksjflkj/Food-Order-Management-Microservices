package com.foodorder.aichat.client.dto;

import java.util.List;

public record MerchantCatalogHealthDTO(
        long total,
        long onSale,
        long offSale,
        long outOfStock,
        long lowStock,
        long missingImage,
        long uncategorized,
        List<Issue> items
) {
    public record Issue(
            Long dishId,
            Long merchantId,
            String dishName,
            Integer status,
            Integer stock,
            List<String> issues
    ) {
    }
}
