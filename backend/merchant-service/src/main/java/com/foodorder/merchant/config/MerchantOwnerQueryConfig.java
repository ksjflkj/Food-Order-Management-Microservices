package com.foodorder.merchant.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(MerchantOwnerQueryProperties.class)
public class MerchantOwnerQueryConfig {
}
