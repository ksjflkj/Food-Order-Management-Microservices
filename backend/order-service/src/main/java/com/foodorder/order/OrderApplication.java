package com.foodorder.order;

import com.foodorder.order.config.OrderProperties;
import com.foodorder.order.config.OrderEventDispatchProperties;
import com.foodorder.order.config.OrderPricingProperties;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;

@MapperScan("com.foodorder.order.mapper")
@EnableFeignClients
@EnableScheduling
@EnableConfigurationProperties({OrderProperties.class, OrderEventDispatchProperties.class, OrderPricingProperties.class, com.foodorder.order.config.OrderFulfillmentProperties.class, com.foodorder.order.config.OrderAfterSaleProperties.class, com.foodorder.order.config.AfterSaleHandlingProperties.class})
@SpringBootApplication
public class OrderApplication {
    public static void main(String[] args) {
        SpringApplication.run(OrderApplication.class, args);
    }

    @Bean
    Clock clock() {
        return Clock.systemDefaultZone();
    }
}
