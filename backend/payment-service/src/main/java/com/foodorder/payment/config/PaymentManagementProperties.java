package com.foodorder.payment.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "foodorder.management")
@Getter
@Setter
public class PaymentManagementProperties {
    /**
     * Credential dedicated to the Prometheus scrape endpoint. It must not be
     * reused for service-to-service or gateway authentication.
     */
    private String prometheusToken;
}
