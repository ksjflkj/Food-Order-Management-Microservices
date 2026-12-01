package com.foodorder.aichat.assistant.tool.copilot;

import java.util.regex.Pattern;

final class MerchantReviewToolSupport {
    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "(?i)(?<![a-z0-9._%+-])[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}(?![a-z0-9._%+-])"
    );
    private static final Pattern ID_CARD_PATTERN = Pattern.compile(
            "(?<![0-9A-Za-z])(?:\\d{17}[0-9Xx]|\\d{15})(?![0-9A-Za-z])"
    );
    private static final Pattern MOBILE_PATTERN = Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");

    private MerchantReviewToolSupport() {
    }

    static String safeSensitiveText(String value) {
        if (value == null || value.isBlank()) {
            return "无";
        }
        String redacted = ID_CARD_PATTERN.matcher(value).replaceAll("[身份证已隐藏]");
        redacted = MOBILE_PATTERN.matcher(redacted).replaceAll("[手机号已隐藏]");
        redacted = EMAIL_PATTERN.matcher(redacted).replaceAll("[邮箱已隐藏]");
        return CopilotToolSupport.safeText(redacted);
    }
}
