package com.foodorder.common.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import feign.FeignException;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(RestControllerAdvice.class)
public class CommonWebAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean
    CommonGlobalExceptionHandler commonGlobalExceptionHandler() {
        return new CommonGlobalExceptionHandler();
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass({FeignException.class, ObjectMapper.class})
    static class FeignExceptionHandlerConfiguration {
        @Bean
        @ConditionalOnMissingBean
        CommonFeignExceptionHandler commonFeignExceptionHandler(ObjectMapper objectMapper) {
            return new CommonFeignExceptionHandler(objectMapper);
        }
    }
}
