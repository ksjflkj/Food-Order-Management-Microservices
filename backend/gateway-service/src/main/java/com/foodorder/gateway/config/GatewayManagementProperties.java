package com.foodorder.gateway.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "foodorder.management")
@Getter
@Setter
public class GatewayManagementProperties {
    /**
     * Credential dedicated to the Prometheus scrape endpoint. It must not be
     * reused for gateway or service-to-service authentication.
     */
    private String prometheusToken;
}
