package com.foodorder.marketing.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({ActivityCacheProperties.class, ActivityBrowseProperties.class})
public class ActivityCacheConfig {
}
