package com.foodorder.product.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({DishCacheProperties.class, UserDishBrowseProperties.class})
public class DishCacheConfig {
}
