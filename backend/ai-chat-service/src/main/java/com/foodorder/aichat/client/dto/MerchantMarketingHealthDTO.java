package com.foodorder.aichat.client.dto;

import java.time.LocalDateTime;
import java.util.List;

public record MerchantMarketingHealthDTO(
        long running,
        long scheduled,
        long ended,
        long disabled,
        long exhausted,
        long expiringSoon,
        List<Item> items
) {
    public record Item(
            String type,
            Long id,
            Long merchantId,
            String name,
            String runtimeStatus,
            boolean exhausted,
            boolean expiringSoon,
            Integer remainCount,
            LocalDateTime startTime,
            LocalDateTime endTime
    ) {
    }
}
