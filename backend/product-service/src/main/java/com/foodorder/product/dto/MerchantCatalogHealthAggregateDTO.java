package com.foodorder.product.dto;

import lombok.Getter;
import lombok.Setter;

/** One-row aggregate returned by the bounded merchant catalog health query. */
@Getter
@Setter
public class MerchantCatalogHealthAggregateDTO {
    private Long total = 0L;
    private Long onSale = 0L;
    private Long offSale = 0L;
    private Long outOfStock = 0L;
    private Long lowStock = 0L;
    private Long missingImage = 0L;
    private Long uncategorized = 0L;
}
