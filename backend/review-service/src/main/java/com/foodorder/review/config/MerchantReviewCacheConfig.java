package com.foodorder.review.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({
        MerchantReviewCacheProperties.class,
        MerchantReviewListProperties.class,
        MerchantReviewInsightProperties.class
})
public class MerchantReviewCacheConfig {
}
