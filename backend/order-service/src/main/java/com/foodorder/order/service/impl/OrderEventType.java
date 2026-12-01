package com.foodorder.order.service.impl;

final class OrderEventType {
    static final String ORDER_PREPARATION_STARTED = "ORDER_PREPARATION_STARTED";
    static final String ORDER_DISPATCHED = "ORDER_DISPATCHED";
    static final String ORDER_DELIVERED = "ORDER_DELIVERED";
    static final String ORDER_FULFILLMENT_ISSUE = "ORDER_FULFILLMENT_ISSUE";
    static final String ORDER_PICKUP_REMINDER = "ORDER_PICKUP_REMINDER";
    static final String ORDER_PAID = "ORDER_PAID";
    static final String ORDER_ACCEPT_REMINDER = "ORDER_ACCEPT_REMINDER";
    static final String ORDER_ACCEPTED = "ORDER_ACCEPTED";
    static final String ORDER_READY_FOR_RECEIPT = "ORDER_READY_FOR_RECEIPT";
    static final String ORDER_CANCELLED = "ORDER_CANCELLED";
    static final String ORDER_COMPLETED = "ORDER_COMPLETED";
    static final String ORDER_PAYMENT_REFUND_REQUESTED = "ORDER_PAYMENT_REFUND_REQUESTED";
    static final String ORDER_REFUND_REQUESTED = "ORDER_REFUND_REQUESTED";
    static final String ORDER_REFUND_REJECTED = "ORDER_REFUND_REJECTED";
    static final String ORDER_ARBITRATION_REQUESTED = "ORDER_ARBITRATION_REQUESTED";
    static final String ORDER_ARBITRATION_RESOLVED = "ORDER_ARBITRATION_RESOLVED";
    static final String ORDER_REFUNDED = "ORDER_REFUNDED";
    static final String SECKILL_ORDER_RELEASE_REQUESTED =
            "SECKILL_ORDER_RELEASE_REQUESTED";

    private OrderEventType() {
    }
}
