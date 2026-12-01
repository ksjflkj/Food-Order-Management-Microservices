package com.foodorder.order.service.impl;

import com.foodorder.common.constant.OrderFulfillmentStatus;

/**
 * 状态值全部委托 common 的权威词表（{@link OrderFulfillmentStatus}）：
 * 保留本类是为了让 impl 包内的既有引用保持原名，编译期常量内联，无运行时开销。
 */
final class OrderStatus {
    static final String PENDING_PAYMENT = OrderFulfillmentStatus.PENDING_PAYMENT;
    static final String PAID = OrderFulfillmentStatus.PAID;
    static final String ACCEPTED = OrderFulfillmentStatus.ACCEPTED;
    static final String READY_FOR_RECEIPT = OrderFulfillmentStatus.READY_FOR_RECEIPT;
    static final String COMPLETED = OrderFulfillmentStatus.COMPLETED;
    // Legacy read compatibility only. New writes use COMPLETED.
    static final String RECEIVED = OrderFulfillmentStatus.RECEIVED;
    static final String CANCELLED = OrderFulfillmentStatus.CANCELLED;
    // Legacy refund states stored in orders.status before refund_status was introduced.
    static final String REFUND_PENDING = OrderFulfillmentStatus.REFUND_PENDING;
    static final String REFUND_REJECTED = OrderFulfillmentStatus.REFUND_REJECTED;
    static final String REFUND_ARBITRATING = OrderFulfillmentStatus.REFUND_ARBITRATING;
    static final String REFUNDED = OrderFulfillmentStatus.REFUNDED;

    private OrderStatus() {
    }
}
