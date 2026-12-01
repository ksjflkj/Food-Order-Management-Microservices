package com.foodorder.seckill.config;

import com.foodorder.seckill.mq.RedisSeckillClusterConsumeBudget;
import com.foodorder.seckill.mq.SeckillClusterConsumeBudget;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({
        SeckillClusterConsumeBudgetProperties.class,
        SeckillMqConsumerProperties.class,
        SeckillDbPoolProperties.class
})
public class SeckillClusterConsumeBudgetConfiguration {
    @Bean
    @ConditionalOnProperty(
            prefix = "foodorder.seckill.cluster-consume-budget",
            name = "enabled",
            havingValue = "true")
    SeckillClusterConsumeBudget redisSeckillClusterConsumeBudget(
            StringRedisTemplate redisTemplate,
            SeckillClusterConsumeBudgetProperties properties) {
        return new RedisSeckillClusterConsumeBudget(redisTemplate, properties);
    }

    @Bean
    @ConditionalOnProperty(
            prefix = "foodorder.seckill.cluster-consume-budget",
            name = "enabled",
            havingValue = "false",
            matchIfMissing = true)
    SeckillClusterConsumeBudget disabledSeckillClusterConsumeBudget() {
        return SeckillClusterConsumeBudget.disabled();
    }
}
