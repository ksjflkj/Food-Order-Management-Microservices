package com.foodorder.common.resilience;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.cloud.openfeign.FeignAutoConfiguration;
import org.springframework.cloud.openfeign.FeignClientSpecification;
import org.springframework.cloud.openfeign.support.FeignHttpMessageConverters;
import org.springframework.context.annotation.Bean;

@AutoConfiguration(before = FeignAutoConfiguration.class)
@ConditionalOnClass(FeignHttpMessageConverters.class)
public class FeignMessageConvertersAutoConfiguration {
    @Bean
    FeignClientSpecification foodOrderFeignMessageConvertersSpecification() {
        // 默认配置在每个客户端子上下文应用，保留局部转换器及显式覆盖的优先级。
        return new FeignClientSpecification("default.foodorderMessageConverters", null,
                new Class<?>[]{FeignMessageConvertersConfiguration.class});
    }
}
