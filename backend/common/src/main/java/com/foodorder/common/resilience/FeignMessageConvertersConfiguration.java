package com.foodorder.common.resilience;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.cloud.openfeign.support.FeignHttpMessageConverters;
import org.springframework.cloud.openfeign.support.HttpMessageConverterCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.http.converter.HttpMessageConverter;

// 仅由 FeignClientSpecification 注册，不能作为父上下文的组件被扫描。
public class FeignMessageConvertersConfiguration {
    @Bean
    @ConditionalOnMissingBean(FeignHttpMessageConverters.class)
    FeignHttpMessageConverters foodOrderFeignHttpMessageConverters(
            ObjectProvider<HttpMessageConverter<?>> messageConverters,
            ObjectProvider<HttpMessageConverterCustomizer> customizers) {
        FeignHttpMessageConverters converters = new FeignHttpMessageConverters(messageConverters, customizers);
        // OpenFeign 5.0.0 懒初始化会过早发布空列表；交给 Spring 发布单例前完成构建。
        converters.getConverters();
        return converters;
    }
}
