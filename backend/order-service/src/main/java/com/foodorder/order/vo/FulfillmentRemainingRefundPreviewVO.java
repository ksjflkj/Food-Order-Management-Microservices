package com.foodorder.order.vo;

public record FulfillmentRemainingRefundPreviewVO(
        String targetType,
        Long targetId,
        Long targetVersion,
        Long activeAfterSaleId,
        AfterSalePreviewVO plan,
        String confirmationDigest) {}
