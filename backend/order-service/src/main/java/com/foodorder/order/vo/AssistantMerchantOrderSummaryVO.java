package com.foodorder.order.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record AssistantMerchantOrderSummaryVO(
        Long id,
        String orderNo,
        Long merchantId,
        String merchantName,
        BigDecimal totalAmount,
        String status,
        String refundStatus,
        String sourceType,
        LocalDateTime createTime
) {
}
