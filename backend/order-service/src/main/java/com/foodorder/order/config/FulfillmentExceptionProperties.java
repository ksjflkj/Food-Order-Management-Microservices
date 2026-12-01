package com.foodorder.order.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import java.time.Duration;

/** 经营时长没有默认值；暂停新纳管不取消已保存的截止和处理责任。 */
@ConfigurationProperties(prefix="foodorder.order.fulfillment.exceptions")
public record FulfillmentExceptionProperties(boolean enrollmentEnabled, boolean scanEnabled, boolean dispatchEnabled,
        boolean workbenchEnabled, String ruleVersion, Duration reminderInterval, Duration merchantFollowup,
        int maxReminders, Long platformOwnerId) {
    public FulfillmentExceptionProperties {
        if (enrollmentEnabled && (ruleVersion==null || !ruleVersion.matches("[A-Za-z0-9_-]{1,64}")
                || !valid(reminderInterval) || !valid(merchantFollowup) || reminderInterval.compareTo(merchantFollowup)>=0
                || maxReminders<1 || maxReminders>10 || platformOwnerId==null || platformOwnerId<=0)) {
            throw new IllegalArgumentException("Fulfillment exceptions require approved follow-up rules and platform owner");
        }
    }
    private static boolean valid(Duration value) {
        return value!=null && value.getSeconds()>0 && value.getNano()==0 && value.compareTo(Duration.ofDays(7))<=0;
    }
}
