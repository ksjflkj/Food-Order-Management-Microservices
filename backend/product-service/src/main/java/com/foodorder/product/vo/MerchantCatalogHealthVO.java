package com.foodorder.product.vo;

import java.util.List;

public record MerchantCatalogHealthVO(
        long total,
        long onSale,
        long offSale,
        long outOfStock,
        long lowStock,
        long missingImage,
        long uncategorized,
        List<Issue> items
) {
    public MerchantCatalogHealthVO {
        items = items == null ? List.of() : List.copyOf(items);
    }

    public record Issue(
            Long dishId,
            Long merchantId,
            String dishName,
            Integer status,
            Integer stock,
            List<String> issues
    ) {
        public Issue {
            issues = issues == null ? List.of() : List.copyOf(issues);
        }
    }
}
