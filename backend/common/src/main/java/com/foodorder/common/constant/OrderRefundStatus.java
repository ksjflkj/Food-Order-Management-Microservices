package com.foodorder.common.constant;

/** 订单退款状态的权威词表。 */
public final class OrderRefundStatus {
    public static final String NONE = "NONE";
    public static final String PENDING = "PENDING";
    public static final String REJECTED = "REJECTED";
    public static final String ARBITRATING = "ARBITRATING";
    public static final String PROCESSING = "PROCESSING";
    public static final String REFUNDED = "REFUNDED";

    private OrderRefundStatus() {
    }

    public static String normalize(String status) {
        return status == null || status.isBlank() ? NONE : status;
    }

    /** 统一的中文展示文案；未知值原样返回，便于保留排障信息。 */
    public static String describe(String status) {
        return switch (normalize(status)) {
            case NONE -> "无退款";
            case PENDING -> "退款待审核";
            case REJECTED -> "退款已拒绝";
            case ARBITRATING -> "平台仲裁中";
            case PROCESSING -> "退款处理中";
            case REFUNDED -> "已退款";
            default -> status;
        };
    }
}
