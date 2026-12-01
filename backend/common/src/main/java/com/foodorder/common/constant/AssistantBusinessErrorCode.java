package com.foodorder.common.constant;

import java.util.Arrays;
import java.util.Optional;
import lombok.Getter;

@Getter
public enum AssistantBusinessErrorCode {
    CART_EMPTY(460),
    CROSS_MERCHANT_CART(461),
    DISH_UNAVAILABLE(462),
    SKU_UNAVAILABLE(463),
    OUT_OF_STOCK(464),
    ADDRESS_UNAVAILABLE(465),
    COUPON_UNAVAILABLE(466),
    PREVIEW_STALE(467),
    CART_TOO_LARGE(468),
    ORDER_UNAVAILABLE(469),
    REFUND_NOT_ELIGIBLE(470),
    REFUND_ALREADY_EXISTS(471),
    REFUND_REASON_INVALID(472),
    REFUND_PREVIEW_STALE(473);

    private final int code;

    AssistantBusinessErrorCode(int code) {
        this.code = code;
    }

    public static Optional<AssistantBusinessErrorCode> fromCode(int code) {
        return Arrays.stream(values()).filter(item -> item.code == code).findFirst();
    }
}
