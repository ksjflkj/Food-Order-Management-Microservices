package com.foodorder.seckill;

import com.foodorder.seckill.config.SeckillMqConsumerProperties;
import com.foodorder.seckill.config.SeckillDbPoolProperties;
import com.foodorder.seckill.config.SeckillPublicActivityProperties;
import com.foodorder.seckill.config.SeckillProperties;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;
import java.time.ZoneId;

@MapperScan("com.foodorder.seckill.mapper")
@EnableFeignClients
@EnableConfigurationProperties({
        SeckillProperties.class,
        SeckillMqConsumerProperties.class,
        SeckillDbPoolProperties.class,
        SeckillPublicActivityProperties.class
})
@EnableScheduling
@SpringBootApplication
public class SeckillApplication {
    @Bean
    Clock clock() {
        return Clock.system(ZoneId.of("Asia/Shanghai"));
    }

    public static void main(String[] args) {
        SpringApplication.run(SeckillApplication.class, args);
    }
}
