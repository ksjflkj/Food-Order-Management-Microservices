package com.foodorder.common.resilience;

import com.alibaba.cloud.circuitbreaker.sentinel.SentinelCircuitBreakerAutoConfiguration;
import com.alibaba.cloud.circuitbreaker.sentinel.SentinelCircuitBreakerFactory;
import feign.Feign;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import org.springframework.cloud.client.circuitbreaker.Customizer;
import org.springframework.context.annotation.Bean;

@AutoConfiguration(before = SentinelCircuitBreakerAutoConfiguration.class)
@ConditionalOnClass({Feign.class, SentinelCircuitBreakerFactory.class})
@ConditionalOnProperty(name = "spring.cloud.openfeign.circuitbreaker.enabled", havingValue = "true")
@EnableConfigurationProperties(FeignBulkheadProperties.class)
public class FeignCircuitBreakerAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean(CircuitBreakerFactory.class)
    @ConditionalOnProperty(
            name = "spring.cloud.circuitbreaker.sentinel.enabled",
            havingValue = "true",
            matchIfMissing = true
    )
    SentinelCircuitBreakerFactory foodOrderSentinelCircuitBreakerFactory(
            FeignBulkheadProperties bulkheadProperties,
            ObjectProvider<Customizer<SentinelCircuitBreakerFactory>> customizers
    ) {
        SentinelCircuitBreakerFactory factory = new FoodOrderSentinelCircuitBreakerFactory(bulkheadProperties);
        customizers.orderedStream().forEach(customizer -> customizer.customize(factory));
        return factory;
    }
}
