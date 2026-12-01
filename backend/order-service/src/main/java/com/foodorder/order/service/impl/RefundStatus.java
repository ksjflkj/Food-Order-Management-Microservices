package com.foodorder.order.service.impl;

import com.foodorder.common.constant.OrderRefundStatus;

final class RefundStatus {
    static final String NONE = OrderRefundStatus.NONE;
    static final String PENDING = OrderRefundStatus.PENDING;
    static final String REJECTED = OrderRefundStatus.REJECTED;
    static final String ARBITRATING = OrderRefundStatus.ARBITRATING;
    static final String PROCESSING = OrderRefundStatus.PROCESSING;
    static final String REFUNDED = OrderRefundStatus.REFUNDED;

    private RefundStatus() {
    }

    static String normalize(String status) {
        return OrderRefundStatus.normalize(status);
    }

    static boolean isBlocking(String status) {
        String normalized = normalize(status);
        return PENDING.equals(normalized)
                || ARBITRATING.equals(normalized)
                || PROCESSING.equals(normalized)
                || REFUNDED.equals(normalized);
    }
}
