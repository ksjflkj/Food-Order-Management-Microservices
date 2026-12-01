package com.foodorder.common.resilience;

import feign.Retryer;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

@AutoConfiguration
@ConditionalOnClass(Retryer.class)
@ConditionalOnProperty(
        name = "foodorder.feign.read-retry.enabled",
        havingValue = "true"
)
@EnableConfigurationProperties(FeignReadRetryProperties.class)
public class FeignReadRetryAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean(Retryer.class)
    Retryer idempotentReadFeignRetryer(FeignReadRetryProperties properties) {
        return new IdempotentReadFeignRetryer(properties);
    }
}
