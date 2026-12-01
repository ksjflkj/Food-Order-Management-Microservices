package com.foodorder.notification.vo;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public record AdminAssistantUnreadSummaryVO(
        long unreadTotal,
        Map<String, Long> categoryCounts,
        LocalDateTime queriedAt,
        List<Item> items
) {
    public AdminAssistantUnreadSummaryVO {
        categoryCounts = categoryCounts == null ? Map.of() : Map.copyOf(categoryCounts);
        items = items == null ? List.of() : List.copyOf(items);
    }

    public record Item(
            Long notificationId,
            String category,
            String title,
            String bizType,
            Long bizId,
            String level,
            LocalDateTime createTime
    ) {
    }
}
