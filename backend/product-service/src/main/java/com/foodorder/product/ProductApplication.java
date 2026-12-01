package com.foodorder.product;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import com.foodorder.product.config.DishLimitProperties;
import org.springframework.cloud.openfeign.EnableFeignClients;

@MapperScan("com.foodorder.product.mapper")
@EnableFeignClients
@SpringBootApplication
@EnableConfigurationProperties(DishLimitProperties.class)
public class ProductApplication {
    public static void main(String[] args) {
        SpringApplication.run(ProductApplication.class, args);
    }
}
