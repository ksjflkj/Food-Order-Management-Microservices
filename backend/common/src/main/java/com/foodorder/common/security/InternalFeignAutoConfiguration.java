package com.foodorder.common.security;

import feign.RequestInterceptor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

@AutoConfiguration
@ConditionalOnClass(RequestInterceptor.class)
@EnableConfigurationProperties(InternalAuthProperties.class)
public class InternalFeignAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean
    InternalTokenStartupValidator internalTokenStartupValidator(InternalAuthProperties properties) {
        return new InternalTokenStartupValidator(properties);
    }

    @Bean
    @ConditionalOnMissingBean(name = "internalTokenRequestInterceptor")
    RequestInterceptor internalTokenRequestInterceptor(
            InternalAuthProperties properties,
            Environment environment
    ) {
        return new InternalTokenRequestInterceptor(properties, resolveServiceName(properties, environment));
    }

    private String resolveServiceName(InternalAuthProperties properties, Environment environment) {
        if (org.springframework.util.StringUtils.hasText(properties.getServiceName())) {
            return properties.getServiceName();
        }
        return environment.getProperty("spring.application.name", "");
    }
}
