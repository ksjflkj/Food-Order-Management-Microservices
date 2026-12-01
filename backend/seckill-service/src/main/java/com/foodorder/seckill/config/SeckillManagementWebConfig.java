package com.foodorder.seckill.config;

import com.foodorder.seckill.controller.SeckillManagementAuthorizationInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class SeckillManagementWebConfig implements WebMvcConfigurer {
    private final SeckillManagementAuthorizationInterceptor authorizationInterceptor;

    public SeckillManagementWebConfig(SeckillManagementAuthorizationInterceptor authorizationInterceptor) {
        this.authorizationInterceptor = authorizationInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authorizationInterceptor)
                .addPathPatterns("/api/seckill/merchant/activities/**", "/api/seckill/admin/**");
    }
}
