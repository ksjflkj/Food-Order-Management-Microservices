package com.foodorder.order.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("foodorder.order.operating")
public record OrderOperatingProperties(@DefaultValue("false") boolean createEnabled) {}
