package com.foodorder.common.constant;

/**
 * 订单履约状态的权威词表（落库值为字符串常量）。此前状态值只在 order-service 的
 * package-private 类里定义，ai-chat 只能裸抄字符串做翻译，两套文案各自漂移
 * （docs/2026-08-16-全面代码审查报告.md 代码质量-中等）：同一 PAID 状态一处译
 * 「待接单」、一处译「已支付（待接单）」，后者还漏了 READY_FOR_RECEIPT。
 * 下沉到 common 后，展示文案与状态值同源，order-service 内部类仅做委托。
 */
public final class OrderFulfillmentStatus {
    public static final String PENDING_PAYMENT = "PENDING_PAYMENT";
    public static final String PAID = "PAID";
    public static final String ACCEPTED = "ACCEPTED";
    public static final String READY_FOR_RECEIPT = "READY_FOR_RECEIPT";
    public static final String COMPLETED = "COMPLETED";
    /** Legacy read compatibility only. New writes use COMPLETED. */
    public static final String RECEIVED = "RECEIVED";
    public static final String CANCELLED = "CANCELLED";
    /** Legacy refund states stored in orders.status before refund_status was introduced. */
    public static final String REFUND_PENDING = "REFUND_PENDING";
    public static final String REFUND_REJECTED = "REFUND_REJECTED";
    public static final String REFUND_ARBITRATING = "REFUND_ARBITRATING";
    public static final String REFUNDED = "REFUNDED";

    private OrderFulfillmentStatus() {
    }

    /** 统一的中文展示文案；未知/历史值原样返回，便于排障时保留原始信息。 */
    public static String describe(String status) {
        if (status == null) {
            return "未知状态";
        }
        return switch (status) {
            case PENDING_PAYMENT -> "待支付";
            case PAID -> "已支付（待接单）";
            case ACCEPTED -> "商家已接单";
            case READY_FOR_RECEIPT -> "已出餐/待收货";
            case COMPLETED, RECEIVED -> "已完成";
            case CANCELLED -> "已取消";
            case REFUND_PENDING -> "退款审核中";
            case REFUND_REJECTED -> "退款已拒绝";
            case REFUND_ARBITRATING -> "平台仲裁中";
            case REFUNDED -> "已退款";
            default -> status;
        };
    }
}
