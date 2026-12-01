package com.foodorder.order.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import java.net.URI;
import java.time.Duration;

/** 默认时长由application提供已确认方案；已纳管数据始终使用原快照。 */
@ConfigurationProperties(prefix = "foodorder.order.after-sale.handling")
public record AfterSaleHandlingProperties(
        boolean enrollmentEnabled,
        boolean historicalAdoptionEnabled,
        boolean autoEscalationEnabled,
        boolean workbenchEnabled,
        String ruleVersion,
        Duration merchantReminder,
        Duration merchantReply,
        Duration arbitration,
        Duration platformReminder,
        String supportUrl) {
    public AfterSaleHandlingProperties {
        if (enrollmentEnabled || historicalAdoptionEnabled || autoEscalationEnabled) {
            if (ruleVersion == null
                    || !ruleVersion.matches("[A-Za-z0-9_-]{1,64}")
                    || !valid(merchantReminder)
                    || !valid(merchantReply)
                    || !valid(arbitration)
                    || !valid(platformReminder)
                    || merchantReminder.compareTo(merchantReply) >= 0
                    || !support(supportUrl))
                throw new IllegalArgumentException(
                        "After-sale handling requires approved durations, rule version and support channel");
        }
    }

    private static boolean valid(Duration value) {
        return value != null
                && value.getSeconds() > 0
                && value.getNano() == 0
                && value.compareTo(Duration.ofDays(30)) <= 0;
    }

    private static boolean support(String value) {
        if (value == null || value.length() > 500) return false;
        try {
            var uri = URI.create(value);
            return ("https".equals(uri.getScheme()) && uri.getHost() != null)
                    || ("tel".equals(uri.getScheme())
                            && uri.getSchemeSpecificPart().matches("\\+?[0-9-]{3,30}"));
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }
}
