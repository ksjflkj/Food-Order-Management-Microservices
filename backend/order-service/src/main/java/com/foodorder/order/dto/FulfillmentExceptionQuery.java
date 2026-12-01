package com.foodorder.order.dto;

public record FulfillmentExceptionQuery(
        Long current,
        Long size,
        Long merchantId,
        String targetType,
        String issueType,
        String handlingStatus,
        Long claimedBy,
        Boolean overdue,
        Boolean includeClosed) {}
