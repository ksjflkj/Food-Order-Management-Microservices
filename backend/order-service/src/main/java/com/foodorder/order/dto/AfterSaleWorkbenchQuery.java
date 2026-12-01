package com.foodorder.order.dto;

public record AfterSaleWorkbenchQuery(
        Long merchantId,
        String phase,
        String claim,
        Long claimedBy,
        Boolean overdue,
        Long current,
        Long size) {}
