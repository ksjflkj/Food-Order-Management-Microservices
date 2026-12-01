package com.foodorder.order.vo;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;

/** 助手受限事实；不包含核销码、凭据、联系人或争议原文。 */
public record FulfillmentSummaryVO(
        String fulfillmentMode,
        Integer fulfillmentVersion,
        String preparationStatus,
        String deliveryStatus,
        LocalDateTime deliveredTime,
        LocalDateTime pickedUpTime,
        Integer openIssueCount,
        FulfillmentPromiseVO promise,
        Pickup pickup,
        Refund refund,
        String nextStep) {
    public FulfillmentSummaryVO(
            String mode,
            Integer version,
            String preparation,
            String delivery,
            LocalDateTime delivered,
            LocalDateTime pickedUp,
            Integer issues) {
        this(
                mode,
                version,
                preparation,
                delivery,
                delivered,
                pickedUp,
                issues,
                null,
                null,
                null,
                null);
    }

    public static FulfillmentSummaryVO from(OrderDetailVO order) {
        return from(
                order.getFulfillmentMode(),
                order.getFulfillmentVersion(),
                order.getPreparationStatus(),
                order.getDeliveryStatus(),
                order.getDeliveredTime(),
                order.getPickedUpTime(),
                order.getOpenIssueCount(),
                order.getFulfillmentPromise(),
                order.getPickupCase(),
                order.getFulfillmentResolution());
    }

    public static FulfillmentSummaryVO from(
            String mode,
            Integer version,
            String preparation,
            String delivery,
            LocalDateTime delivered,
            LocalDateTime pickedUp,
            Integer issues,
            FulfillmentPromiseVO promise,
            PickupCaseVO pickup,
            FulfillmentResolutionVO resolution) {
        var detail = pickup == null ? null : pickup.detail();
        var progress = resolution == null ? null : resolution.progress();
        String next =
                detail != null && "MANUAL_REQUIRED".equals(detail.stage())
                        ? "等待平台处理自提异常"
                        : detail != null
                                        && detail.currentProposalId() != null
                                        && !"CLOSED".equals(detail.stage())
                                ? "请打开订单核对当前改约提议及有效期"
                                : progress != null && progress.activeAfterSaleId() != null
                                        ? "请在原售后查看退款及资源恢复进度"
                                        : issues != null && issues > 0
                                                ? "等待履约问题处理"
                                                : "WAIT_PICKUP".equals(delivery)
                                                        ? "到店后打开订单查看自提资格与自提码"
                                                        : "请在订单详情查看当前可用操作";
        return version == null
                ? null
                : new FulfillmentSummaryVO(
                        mode,
                        version,
                        preparation,
                        delivery,
                        delivered,
                        pickedUp,
                        issues,
                        promise,
                        detail == null
                                ? null
                                : new Pickup(
                                        detail.stage(),
                                        detail.originalDeadline(),
                                        detail.effectiveDeadline(),
                                        detail.foodStatus(),
                                        detail.currentProposalId() != null),
                        progress == null
                                ? null
                                : new Refund(
                                        progress.activeAfterSaleId(),
                                        progress.resourcesCompleted(),
                                        progress.fullRemainingRefundCompleted()),
                        next);
    }

    public record Pickup(
            String stage,
            OffsetDateTime originalDeadline,
            OffsetDateTime effectiveDeadline,
            String foodStatus,
            boolean hasProposalReference) {}

    public record Refund(
            Long activeAfterSaleId,
            boolean resourcesCompleted,
            boolean fullRemainingRefundCompleted) {}
}
