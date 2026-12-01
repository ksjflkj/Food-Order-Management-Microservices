package com.foodorder.authuser.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(UserSummaryCacheProperties.class)
public class UserSummaryCacheConfig {
}
