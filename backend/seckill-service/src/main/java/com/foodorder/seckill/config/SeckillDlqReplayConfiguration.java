package com.foodorder.seckill.config;

import com.foodorder.seckill.mq.RedisSeckillDlqReplayBudget;
import com.foodorder.seckill.mq.SeckillDlqReplayBudget;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SeckillDlqReplayProperties.class)
public class SeckillDlqReplayConfiguration {
    @Bean
    SeckillDlqReplayBudget seckillDlqReplayBudget(
            StringRedisTemplate redisTemplate,
            SeckillDlqReplayProperties properties) {
        return new RedisSeckillDlqReplayBudget(redisTemplate, properties);
    }
}
