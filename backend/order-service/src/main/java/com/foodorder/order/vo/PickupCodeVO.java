package com.foodorder.order.vo;

import java.time.LocalDateTime;
/** 只供已认证订单所有者的专用接口；禁止进入订单详情、助手和通知载荷。 */
public record PickupCodeVO(Long orderId, String code, LocalDateTime expiresAt, int generation) {
    @Override public String toString() { return "PickupCodeVO[orderId=" + orderId + ", code=REDACTED]"; }
}
