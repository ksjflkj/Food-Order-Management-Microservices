package com.foodorder.marketing.vo;

import java.time.LocalDateTime;
import java.util.List;

public record MerchantMarketingHealthVO(
        long running,
        long scheduled,
        long ended,
        long disabled,
        long exhausted,
        long expiringSoon,
        List<Item> items
) {
    public MerchantMarketingHealthVO {
        items = items == null ? List.of() : List.copyOf(items);
    }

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
