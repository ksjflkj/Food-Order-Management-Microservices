package com.foodorder.order.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import java.time.Duration;
import java.util.Set;

@ConfigurationProperties(prefix = "foodorder.order.fulfillment")
public record OrderFulfillmentProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue Set<Long> merchantIds,
        @DefaultValue("false") boolean pickupEnabled,
        @DefaultValue("") String pickupActiveVersion,
        @DefaultValue("") String pickupActiveKey,
        @DefaultValue("") String pickupPreviousKeys,
        @DefaultValue("24h") Duration pickupCodeTtl,
        @DefaultValue("2h") Duration pickupWaitTimeout,
        @DefaultValue("5") int pickupMaxAttempts,
        @DefaultValue("15m") Duration pickupLockDuration,
        @DefaultValue("false") boolean autoConfirmEnabled,
        @DefaultValue("24h") Duration deliveredConfirmTimeout,
        @DefaultValue("100") int batchSize) {
    public OrderFulfillmentProperties {
        merchantIds = merchantIds == null ? Set.of() : Set.copyOf(merchantIds);
        if (merchantIds.stream().anyMatch(id -> id <= 0)
                || batchSize < 1
                || batchSize > 500
                || pickupMaxAttempts < 1
                || pickupMaxAttempts > 10) {
            throw new IllegalArgumentException("Invalid fulfillment limits");
        }
        for (Duration value :
                new Duration[] {
                    pickupCodeTtl, pickupWaitTimeout, pickupLockDuration, deliveredConfirmTimeout
                }) {
            if (value == null
                    || value.isNegative()
                    || value.isZero()
                    || value.compareTo(Duration.ofDays(7)) > 0) {
                throw new IllegalArgumentException("Invalid fulfillment timeout");
            }
        }
        if (pickupEnabled
                && (!enabled
                        || pickupActiveVersion == null
                        || pickupActiveVersion.isBlank()
                        || pickupActiveKey == null
                        || pickupActiveKey.isBlank())) {
            throw new IllegalArgumentException(
                    "Pickup requires enabled fulfillment and a configured active key");
        }
    }

    public boolean canCreate(Long merchantId) {
        return enabled && merchantId != null && merchantIds.contains(merchantId);
    }

    public boolean canCreatePickup(Long merchantId) {
        return pickupEnabled && canCreate(merchantId);
    }

    public static OrderFulfillmentProperties disabled() {
        return new OrderFulfillmentProperties(
                false,
                Set.of(),
                false,
                "",
                "",
                "",
                Duration.ofHours(24),
                Duration.ofHours(2),
                5,
                Duration.ofMinutes(15),
                false,
                Duration.ofHours(24),
                100);
    }

    @Override
    public String toString() {
        return "OrderFulfillmentProperties[enabled="
                + enabled
                + ", pickupEnabled="
                + pickupEnabled
                + "]";
    }
}
