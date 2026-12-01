package com.foodorder.order.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import java.time.Duration;
import java.util.Set;

/** 未批准的经营参数没有默认值；开关只控制新订单，已有协议按快照继续处理。 */
@ConfigurationProperties(prefix = "foodorder.order.fulfillment.promise")
public record FulfillmentPromiseProperties(boolean enrollmentEnabled, Set<Long> merchantIds,
        String ruleVersion, Duration maxReadyWait, Duration maxDeliveryWait) {
    public FulfillmentPromiseProperties {
        merchantIds = merchantIds == null ? Set.of() : Set.copyOf(merchantIds);
        if (merchantIds.stream().anyMatch(id -> id <= 0)
                || enrollmentEnabled && (merchantIds.isEmpty() || ruleVersion == null
                || !ruleVersion.matches("[A-Za-z0-9_-]{1,64}") || !valid(maxReadyWait)
                || !valid(maxDeliveryWait) || maxDeliveryWait.compareTo(maxReadyWait) < 0)) {
            throw new IllegalArgumentException("Fulfillment promise requires approved rules, limits and merchants");
        }
    }
    private static boolean valid(Duration duration) {
        return duration != null && duration.getSeconds() > 0 && duration.getNano() == 0
                && duration.compareTo(Duration.ofHours(24)) <= 0;
    }
    public boolean canEnroll(Long merchantId) { return enrollmentEnabled && merchantIds.contains(merchantId); }
}
