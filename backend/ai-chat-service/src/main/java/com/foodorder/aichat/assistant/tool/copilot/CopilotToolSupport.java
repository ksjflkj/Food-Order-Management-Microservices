package com.foodorder.aichat.assistant.tool.copilot;

import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.AssistantRemoteCall;
import com.foodorder.common.constant.OrderRefundStatus;
import com.foodorder.common.result.Result;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.function.Supplier;

final class CopilotToolSupport {
    static final int LOW_STOCK_THRESHOLD = 10;
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private CopilotToolSupport() {
    }

    static <T> T requireData(Supplier<Result<T>> request) {
        return AssistantRemoteCall.requireData(request, "下游查询暂时不可用");
    }

    static Long scopeMerchantId(Long requestedMerchantId, AssistantRequestContext context) {
        return requestedMerchantId != null ? requestedMerchantId : context.merchantId();
    }

    static String safeText(String value) {
        if (value == null || value.isBlank()) {
            return "无";
        }
        String sanitized = value
                .replaceAll("[\\r\\n]+", " ")
                .replace("`", "'")
                .replace("【", "[")
                .replace("】", "]")
                .replaceAll("[=＝]{2,}", "=")
                .trim();
        return sanitized.length() <= 160 ? sanitized : sanitized.substring(0, 160) + "…";
    }

    static String money(BigDecimal value) {
        return "¥" + decimal(value);
    }

    static String percent(BigDecimal value) {
        return decimal(value) + "%";
    }

    static String decimal(BigDecimal value) {
        return value == null
                ? "0.00"
                : value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    static long zero(Long value) {
        return value == null ? 0L : value;
    }

    static int zero(Integer value) {
        return value == null ? 0 : value;
    }

    static BigDecimal zero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    static String time(LocalDateTime value) {
        return value == null ? "未知时间" : value.format(TIME_FORMATTER);
    }

    // 状态文案统一走 common 词表：此前本类与 BusinessContextServiceImpl 各维护一套且已漂移
    // （PAID 两种译法、后者漏 READY_FOR_RECEIPT），见审查报告代码质量-中等。
    static String orderStatus(String status) {
        return com.foodorder.common.constant.OrderFulfillmentStatus.describe(status);
    }

    static String refundStatus(String status) {
        return safeText(OrderRefundStatus.describe(status));
    }
}
