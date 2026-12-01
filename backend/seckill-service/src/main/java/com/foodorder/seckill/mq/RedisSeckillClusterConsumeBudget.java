package com.foodorder.seckill.mq;

import com.foodorder.seckill.config.SeckillClusterConsumeBudgetProperties;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.util.List;

public class RedisSeckillClusterConsumeBudget implements SeckillClusterConsumeBudget {
    private static final DefaultRedisScript<Long> CONSUME_SCRIPT = new DefaultRedisScript<>("""
            local now = redis.call('TIME')
            local bucket = math.floor(tonumber(now[1]) / tonumber(ARGV[1]))
            local bucketValue = tostring(bucket)
            local currentBucket = redis.call('HGET', KEYS[1], 'bucket')
            local current
            if currentBucket ~= bucketValue then
                redis.call('DEL', KEYS[1])
                redis.call('HSET', KEYS[1], 'bucket', bucketValue, 'count', 1)
                current = 1
            else
                current = redis.call('HINCRBY', KEYS[1], 'count', 1)
            end
            local ttl = redis.call('TTL', KEYS[1])
            if ttl < tonumber(ARGV[1]) then
                redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1]) + 1)
            end
            if current <= tonumber(ARGV[2]) then
                return 1
            end
            return 0
            """, Long.class);

    private final StringRedisTemplate redisTemplate;
    private final SeckillClusterConsumeBudgetProperties properties;

    public RedisSeckillClusterConsumeBudget(
            StringRedisTemplate redisTemplate,
            SeckillClusterConsumeBudgetProperties properties) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
    }

    @Override
    public Decision acquire() {
        try {
            Long result = redisTemplate.execute(
                    CONSUME_SCRIPT,
                    List.of(properties.keyPrefix()),
                    String.valueOf(properties.window().toSeconds()),
                    String.valueOf(properties.permitsPerWindow()));
            if (result == null) {
                return Decision.UNAVAILABLE;
            }
            return result == 1L ? Decision.ALLOWED : Decision.REJECTED;
        } catch (RuntimeException ex) {
            return Decision.UNAVAILABLE;
        }
    }
}
