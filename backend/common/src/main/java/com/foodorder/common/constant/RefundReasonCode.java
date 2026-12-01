package com.foodorder.common.constant;

import lombok.Getter;

@Getter
public enum RefundReasonCode {
    WRONG_ORDER("下错订单", false),
    WRONG_ADDRESS("地址错误", false),
    WAIT_TOO_LONG("等待过久", false),
    MISSING_ITEMS("少送漏送", false),
    SPILLED("商品洒漏", false),
    QUALITY("质量问题", false),
    NOT_AS_DESCRIBED("与描述不符", false),
    OTHER("其他", true);

    private final String label;
    private final boolean detailsRequired;

    RefundReasonCode(String label, boolean detailsRequired) {
        this.label = label;
        this.detailsRequired = detailsRequired;
    }

}
