package com.foodorder.order.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import java.time.Duration;

/** 未经经营确认的时长不提供默认值；规则只影响新纳管订单。 */
@ConfigurationProperties(prefix = "foodorder.order.fulfillment.pickup-case")
public record PickupCaseProperties(
        boolean enrollmentEnabled,
        boolean scanEnabled,
        String ruleVersion,
        Duration retention,
        Duration reminderInterval,
        int maxReminders,
        int maxContacts,
        Duration maxRetention,
        Duration proposalTtl) {
    public PickupCaseProperties {
        if (enrollmentEnabled
                && (ruleVersion == null
                        || !ruleVersion.matches("[A-Za-z0-9_-]{1,64}")
                        || !valid(retention)
                        || !valid(reminderInterval)
                        || !valid(maxRetention)
                        || !valid(proposalTtl)
                        || reminderInterval.compareTo(retention) >= 0
                        || maxRetention.compareTo(retention) < 0
                        || maxReminders < 1
                        || maxReminders > 10
                        || maxContacts < 1
                        || maxContacts > 10))
            throw new IllegalArgumentException(
                    "Pickup cases require approved retention, contact and rescheduling rules");
    }

    private static boolean valid(Duration value) {
        return value != null
                && value.getSeconds() > 0
                && value.getNano() == 0
                && value.compareTo(Duration.ofDays(7)) <= 0;
    }
}
