package com.foodorder.order.service;

import com.foodorder.common.constant.AssistantBusinessErrorCode;
import com.foodorder.common.constant.RefundReasonCode;
import com.foodorder.common.exception.BusinessException;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

public final class RefundReasonPolicy {
    public static final int MAX_DETAILS_LENGTH = 120;
    private static final Set<RefundReasonCode> REFUND_REASONS = EnumSet.of(
            RefundReasonCode.WRONG_ORDER,
            RefundReasonCode.WRONG_ADDRESS,
            RefundReasonCode.WAIT_TOO_LONG,
            RefundReasonCode.OTHER
    );
    private static final Set<RefundReasonCode> AFTER_SALES_REASONS = EnumSet.of(
            RefundReasonCode.MISSING_ITEMS,
            RefundReasonCode.SPILLED,
            RefundReasonCode.QUALITY,
            RefundReasonCode.NOT_AS_DESCRIBED,
            RefundReasonCode.OTHER
    );

    private RefundReasonPolicy() {
    }

    public static List<RefundReasonCode> allowedReasons(String refundMode) {
        Set<RefundReasonCode> reasons = "AFTER_SALES".equals(refundMode)
                ? AFTER_SALES_REASONS
                : REFUND_REASONS;
        return List.copyOf(reasons);
    }

    public static String resolve(String refundMode, RefundReasonCode code, String details) {
        if (code == null || !allowedReasons(refundMode).contains(code)) {
            throw invalid("请选择当前退款类型支持的原因");
        }
        String normalizedDetails = details == null ? "" : details.trim();
        if (normalizedDetails.length() > MAX_DETAILS_LENGTH) {
            throw invalid("补充说明不能超过" + MAX_DETAILS_LENGTH + "个字符");
        }
        if (code.isDetailsRequired() && normalizedDetails.isBlank()) {
            throw invalid("选择其他原因时必须补充说明");
        }
        return normalizedDetails.isBlank()
                ? code.getLabel()
                : code.getLabel() + "：" + normalizedDetails;
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(
                AssistantBusinessErrorCode.REFUND_REASON_INVALID.getCode(), message
        );
    }
}
