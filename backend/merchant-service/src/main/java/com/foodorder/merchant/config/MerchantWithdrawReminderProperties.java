package com.foodorder.merchant.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import java.time.Duration;
import java.util.Set;

/** 提醒时限没有经营默认值；技术扫描预算与业务时限分开。 */
@ConfigurationProperties("foodorder.merchant.withdrawal-reminder")
public record MerchantWithdrawReminderProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue Set<Long> merchantIds,
        String ruleVersion,
        Duration reviewAfter,
        Duration readyAfter,
        Duration unknownAfter,
        @DefaultValue("30s") Duration batchDeadline) {
    public MerchantWithdrawReminderProperties {
        merchantIds = merchantIds == null ? Set.of() : Set.copyOf(merchantIds);
        if (merchantIds.size() > 200
                || merchantIds.stream().anyMatch(id -> id <= 0)
                || batchDeadline == null
                || batchDeadline.isNegative()
                || batchDeadline.isZero()
                || batchDeadline.compareTo(Duration.ofMinutes(1)) > 0
                || enabled
                        && (merchantIds.isEmpty()
                                || ruleVersion == null
                                || !ruleVersion.matches("[A-Z][A-Z0-9_]{0,79}")
                                || !valid(reviewAfter)
                                || !valid(readyAfter)
                                || !valid(unknownAfter)))
            throw new IllegalArgumentException(
                    "Explicit reminder scope, rule version and positive whole-second time limits required");
    }

    private static boolean valid(Duration duration) {
        return duration != null
                && !duration.isNegative()
                && !duration.isZero()
                && duration.getNano() == 0
                && duration.compareTo(Duration.ofDays(365)) <= 0;
    }

    public long seconds(String stage) {
        return switch (stage) {
            case "REVIEW" -> reviewAfter.toSeconds();
            case "READY" -> readyAfter.toSeconds();
            case "UNKNOWN" -> unknownAfter.toSeconds();
            default -> throw new IllegalArgumentException("Invalid reminder stage");
        };
    }
}
