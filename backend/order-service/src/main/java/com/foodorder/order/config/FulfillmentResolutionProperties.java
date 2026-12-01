package com.foodorder.order.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix="foodorder.order.fulfillment.resolution")
public record FulfillmentResolutionProperties(boolean operationsEnabled,boolean scanEnabled) { }
