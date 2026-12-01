package com.foodorder.notification.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "foodorder.management")
@Getter
@Setter
public class NotificationManagementProperties {
    /** Dedicated credential for the optional Prometheus scrape endpoint. */
    private String prometheusToken;
}
