package com.foodorder.marketing.vo;

import java.time.LocalDateTime;

public record AssistantActivityVO(
        Long id,
        String name,
        String description,
        String rules,
        LocalDateTime startTime,
        LocalDateTime endTime,
        Long merchantId,
        String merchantName
) {
    public static AssistantActivityVO from(ActivityVO activity) {
        return new AssistantActivityVO(
                activity.getId(),
                activity.getName(),
                truncate(activity.getDescription(), 200),
                truncate(activity.getRules(), 500),
                activity.getStartTime(),
                activity.getEndTime(),
                activity.getMerchantId(),
                activity.getMerchantName()
        );
    }

    private static String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
