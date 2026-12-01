package com.foodorder.common.security;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(WebMvcConfigurer.class)
@EnableConfigurationProperties({InternalAuthProperties.class, GatewayAuthProperties.class})
public class InternalApiAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean
    ApiTokenStartupValidator apiTokenStartupValidator(
            InternalAuthProperties internalProperties,
            GatewayAuthProperties gatewayProperties
    ) {
        return new ApiTokenStartupValidator(internalProperties, gatewayProperties);
    }

    @Bean
    @ConditionalOnMissingBean
    InternalRequestAuthInterceptor internalRequestAuthInterceptor(
            InternalAuthProperties internalProperties,
            GatewayAuthProperties gatewayProperties
    ) {
        return new InternalRequestAuthInterceptor(internalProperties, gatewayProperties);
    }

    @Bean
    WebMvcConfigurer internalRequestAuthWebMvcConfigurer(InternalRequestAuthInterceptor internalRequestAuthInterceptor) {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(internalRequestAuthInterceptor)
                        .addPathPatterns("/internal/**", "/api/**");
            }
        };
    }
}
