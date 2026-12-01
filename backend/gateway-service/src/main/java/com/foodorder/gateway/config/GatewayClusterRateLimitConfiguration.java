package com.foodorder.gateway.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(GatewayClusterRateLimitProperties.class)
public class GatewayClusterRateLimitConfiguration {
}
