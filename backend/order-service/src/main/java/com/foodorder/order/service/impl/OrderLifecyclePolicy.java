package com.foodorder.order.service.impl;

import com.foodorder.order.config.OrderProperties;
import com.foodorder.order.entity.Order;

import java.time.Clock;
import java.time.LocalDateTime;

final class OrderLifecyclePolicy {
    static final String REFUND_MODE_AUTO_CANCEL = "AUTO_CANCEL";
    static final String REFUND_MODE_REFUND = "REFUND";
    static final String REFUND_MODE_AFTER_SALES = "AFTER_SALES";

    private final OrderProperties properties;
    private final Clock clock;

    OrderLifecyclePolicy(OrderProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    String fulfillmentStatus(Order order) {
        String status = order.getStatus();
        if (OrderStatus.RECEIVED.equals(status)) {
            return OrderStatus.COMPLETED;
        }
        if (OrderStatus.REFUND_PENDING.equals(status)
                || OrderStatus.REFUND_REJECTED.equals(status)
                || OrderStatus.REFUND_ARBITRATING.equals(status)) {
            return order.getReceivedTime() == null ? OrderStatus.ACCEPTED : OrderStatus.COMPLETED;
        }
        return status;
    }

    String refundStatus(Order order) {
        if (OrderStatus.REFUND_PENDING.equals(order.getStatus())) {
            return RefundStatus.PENDING;
        }
        if (OrderStatus.REFUND_REJECTED.equals(order.getStatus())) {
            return RefundStatus.REJECTED;
        }
        if (OrderStatus.REFUND_ARBITRATING.equals(order.getStatus())) {
            return RefundStatus.ARBITRATING;
        }
        if (OrderStatus.REFUNDED.equals(order.getStatus())) {
            return RefundStatus.REFUNDED;
        }
        return RefundStatus.normalize(order.getRefundStatus());
    }

    boolean canCancel(Order order) {
        String status = fulfillmentStatus(order);
        return (OrderStatus.PENDING_PAYMENT.equals(status) || OrderStatus.PAID.equals(status))
                && RefundStatus.NONE.equals(refundStatus(order));
    }

    boolean canApplyRefund(Order order) {
        String status = fulfillmentStatus(order);
        String refundStatus = refundStatus(order);
        if ((OrderStatus.ACCEPTED.equals(status) || OrderStatus.READY_FOR_RECEIPT.equals(status))
                && RefundStatus.NONE.equals(refundStatus)) {
            return true;
        }
        return OrderStatus.COMPLETED.equals(status)
                && (RefundStatus.NONE.equals(refundStatus) || RefundStatus.REJECTED.equals(refundStatus))
                && isAfterSalesAvailable(order);
    }

    boolean canConfirmReceived(Order order) {
        return (!Integer.valueOf(1).equals(order.getFulfillmentVersion())
                || "DELIVERED".equals(order.getDeliveryStatus()) && "DELIVERY".equals(order.getFulfillmentMode())
                   && Integer.valueOf(0).equals(order.getOpenIssueCount()))
                && OrderStatus.READY_FOR_RECEIPT.equals(fulfillmentStatus(order))
                && !RefundStatus.isBlocking(refundStatus(order));
    }

    boolean canAccept(Order order) {
        return OrderStatus.PAID.equals(fulfillmentStatus(order))
                && RefundStatus.NONE.equals(refundStatus(order));
    }

    boolean canMarkReady(Order order) {
        String refundStatus = refundStatus(order);
        return (!Integer.valueOf(1).equals(order.getFulfillmentVersion()) || "PREPARING".equals(order.getPreparationStatus()))
                && OrderStatus.ACCEPTED.equals(fulfillmentStatus(order))
                && (RefundStatus.NONE.equals(refundStatus) || RefundStatus.REJECTED.equals(refundStatus));
    }

    boolean canReviewRefund(Order order) {
        return RefundStatus.PENDING.equals(refundStatus(order));
    }

    boolean canEscalate(Order order) {
        return RefundStatus.REJECTED.equals(refundStatus(order));
    }

    boolean canArbitrate(Order order) {
        return RefundStatus.ARBITRATING.equals(refundStatus(order));
    }

    boolean canReview(Order order) {
        return OrderStatus.COMPLETED.equals(fulfillmentStatus(order))
                && !RefundStatus.REFUNDED.equals(refundStatus(order));
    }

    String refundMode(Order order) {
        String status = order.getRefundOriginStatus() == null
                ? fulfillmentStatus(order)
                : normalizeOriginStatus(order.getRefundOriginStatus());
        if (OrderStatus.PAID.equals(status)) {
            return REFUND_MODE_AUTO_CANCEL;
        }
        if (OrderStatus.COMPLETED.equals(status)) {
            return REFUND_MODE_AFTER_SALES;
        }
        return REFUND_MODE_REFUND;
    }

    LocalDateTime afterSalesDeadline(Order order) {
        LocalDateTime completedTime = completedTime(order);
        return completedTime == null ? null : completedTime.plus(properties.afterSalesWindow());
    }

    boolean shouldRestoreReservedResources(Order order) {
        String origin = normalizeOriginStatus(order.getRefundOriginStatus());
        if (origin == null) {
            // Compatibility for historical rows before refund_origin_status existed.
            origin = order.getReceivedTime() == null ? OrderStatus.ACCEPTED : OrderStatus.COMPLETED;
        }
        return (OrderStatus.PAID.equals(origin) || OrderStatus.ACCEPTED.equals(origin))
                && (!Integer.valueOf(1).equals(order.getFulfillmentVersion()) || "NOT_STARTED".equals(order.getPreparationStatus()));
    }

    String resourceCompensationDescription(Order order) {
        return shouldRestoreReservedResources(order)
                ? "退款到账后恢复库存、优惠券和秒杀购买资格"
                : Integer.valueOf(1).equals(order.getFulfillmentVersion())
                  ? "商品已开始制作，退款到账后不恢复库存、优惠券或秒杀购买资格"
                  : "商品已出餐，退款到账后不恢复库存、优惠券或秒杀购买资格";
    }

    private boolean isAfterSalesAvailable(Order order) {
        LocalDateTime deadline = afterSalesDeadline(order);
        return deadline != null && !now().isAfter(deadline);
    }

    private LocalDateTime completedTime(Order order) {
        if (order.getCompletedTime() != null) {
            return order.getCompletedTime();
        }
        if (order.getReceivedTime() != null) {
            return order.getReceivedTime();
        }
        return OrderStatus.COMPLETED.equals(fulfillmentStatus(order)) ? order.getUpdateTime() : null;
    }

    private String normalizeOriginStatus(String status) {
        return OrderStatus.RECEIVED.equals(status) ? OrderStatus.COMPLETED : status;
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), clock.getZone());
    }
}
