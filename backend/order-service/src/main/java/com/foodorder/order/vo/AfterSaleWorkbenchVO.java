package com.foodorder.order.vo;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public record AfterSaleWorkbenchVO(
        long current,
        long size,
        long total,
        Map<String, Long> counts,
        OffsetDateTime queriedAt,
        String source,
        List<Item> records) {
    public record Item(
            Long id,
            Long orderId,
            String orderNo,
            Long merchantId,
            String merchantName,
            String afterSaleNo,
            String status,
            String phase,
            BigDecimal userRefund,
            OffsetDateTime acceptedAt,
            AfterSaleHandlingVO handling,
            boolean overdue,
            boolean noticeIssue,
            List<String> pendingEffects) {}
}
