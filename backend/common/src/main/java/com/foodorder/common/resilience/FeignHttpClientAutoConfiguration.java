package com.foodorder.common.resilience;

import feign.hc5.ApacheHttp5Client;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.cloud.openfeign.FeignAutoConfiguration;
import org.springframework.cloud.openfeign.clientconfig.HttpClient5FeignConfiguration.HttpClientBuilderCustomizer;
import org.springframework.cloud.openfeign.loadbalancer.FeignLoadBalancerAutoConfiguration;
import org.springframework.context.annotation.Bean;

/** Keep physical requests within the budget owned by IdempotentReadFeignRetryer. */
@AutoConfiguration(before = {FeignAutoConfiguration.class, FeignLoadBalancerAutoConfiguration.class})
@ConditionalOnClass({ApacheHttp5Client.class, HttpClientBuilderCustomizer.class})
public class FeignHttpClientAutoConfiguration {
    @Bean
    HttpClientBuilderCustomizer feignDisableTransportRetries() {
        // HttpURLConnection and HC5 both retry below Feign unless the transport is explicit.
        return builder -> builder.disableAutomaticRetries();
    }
}
