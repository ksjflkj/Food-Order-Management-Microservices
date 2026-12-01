package com.foodorder.order.vo;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public record FulfillmentExceptionQueueVO(
        long current,
        long size,
        long total,
        Map<String, Long> counts,
        OffsetDateTime queriedAt,
        List<Item> records) {
    public record Item(
            String targetType,
            Long targetId,
            Long orderId,
            String orderNo,
            Long merchantId,
            String issueType,
            String handlingStatus,
            Long rowVersion,
            Long claimedBy,
            Long responsibleId,
            OffsetDateTime originalDueAt,
            OffsetDateTime nextFollowupAt,
            String note) {}
}
