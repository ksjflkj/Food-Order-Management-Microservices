package com.foodorder.order.vo;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

public record AssistantRefundEligibilityVO(
        Long orderId,
        String orderNo,
        Long merchantId,
        String merchantName,
        BigDecimal orderAmount,
        String orderStatus,
        String refundStatus,
        String refundMode,
        boolean canApply,
        boolean canEscalate,
        LocalDateTime applicationDeadline,
        String existingReason,
        String rejectReason,
        String processMessage,
        String orderPath,
        Instant queriedAt,
        List<ReasonOption> allowedReasons
) {
    public AssistantRefundEligibilityVO {
        allowedReasons = allowedReasons == null ? List.of() : List.copyOf(allowedReasons);
    }

    public record ReasonOption(String code, String label, boolean detailsRequired) {
    }
}
