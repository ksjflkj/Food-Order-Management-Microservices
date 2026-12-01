package com.foodorder.order.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import java.time.Duration;
import java.util.Set;

@ConfigurationProperties(prefix = "foodorder.order.after-sale")
public record OrderAfterSaleProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("false") boolean applyEnabled,
        @DefaultValue Set<Long> merchantIds,
        @DefaultValue("24h") Duration completedWindow) {
    public OrderAfterSaleProperties {
        merchantIds = merchantIds == null ? Set.of() : Set.copyOf(merchantIds);
        if (applyEnabled && !enabled
                || merchantIds.stream().anyMatch(id -> id <= 0)
                || completedWindow == null
                || completedWindow.isNegative()
                || completedWindow.isZero()
                || completedWindow.compareTo(Duration.ofDays(30)) > 0)
            throw new IllegalArgumentException("Invalid after-sale configuration");
    }

    public boolean canApply(Long merchantId) {
        return enabled && applyEnabled && merchantIds.contains(merchantId);
    }
}
