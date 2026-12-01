package com.foodorder.seckill.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "foodorder.management")
@Getter
@Setter
public class SeckillManagementProperties {
    /**
     * Dedicated credential for the optional Prometheus scrape endpoint.
     * It must not be reused for gateway or service-to-service authentication.
     */
    private String prometheusToken;
}
