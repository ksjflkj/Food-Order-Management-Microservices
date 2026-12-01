package com.foodorder.order.vo;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public record FulfillmentResolutionVO(
        Progress progress, List<Link> links, List<Compensation> compensations) {
    public record Progress(
            Long activeAfterSaleId,
            Long remainingQuantity,
            BigDecimal goodsRemaining,
            BigDecimal packagingRemaining,
            BigDecimal deliveryRemaining,
            BigDecimal subsidyRemaining,
            boolean resourcesCompleted,
            boolean fullRemainingRefundCompleted) {}

    public record Link(
            Long id,
            String targetType,
            Long targetId,
            Long afterSaleId,
            String source,
            String actorType,
            Long actorId,
            String basis,
            OffsetDateTime createdAt,
            String afterSaleNo,
            String status,
            BigDecimal userRefund,
            BigDecimal platformSubsidyWithdrawal,
            Boolean resourceCompleted,
            Integer pendingEffects,
            String paymentRequestNo,
            String refundNo) {}

    public record Compensation(
            Long id,
            String targetType,
            Long targetId,
            String actorType,
            Long actorId,
            BigDecimal requestedAmount,
            String borneBy,
            String status,
            String basis,
            OffsetDateTime createdAt) {}
}
