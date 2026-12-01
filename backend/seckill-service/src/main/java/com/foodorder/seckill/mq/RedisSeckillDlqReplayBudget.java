package com.foodorder.seckill.mq;

import com.foodorder.seckill.config.SeckillDlqReplayProperties;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.util.List;

public class RedisSeckillDlqReplayBudget implements SeckillDlqReplayBudget {
    private static final DefaultRedisScript<Long> ACQUIRE_SCRIPT = new DefaultRedisScript<>("""
            local now = redis.call('TIME')
            local bucket = math.floor(tonumber(now[1]) / tonumber(ARGV[1]))
            local bucketValue = tostring(bucket)
            local currentBucket = redis.call('HGET', KEYS[1], 'bucket')
            local current = 0
            if currentBucket == bucketValue then
                current = tonumber(redis.call('HGET', KEYS[1], 'count') or '0')
            end
            local requested = tonumber(ARGV[3])
            if current + requested > tonumber(ARGV[2]) then
                return 0
            end
            if currentBucket ~= bucketValue then
                redis.call('DEL', KEYS[1])
                redis.call('HSET', KEYS[1], 'bucket', bucketValue, 'count', requested)
            else
                redis.call('HINCRBY', KEYS[1], 'count', requested)
            end
            redis.call('EXPIRE', KEYS[1], tonumber(ARGV[1]) + 1)
            return 1
            """, Long.class);

    private final StringRedisTemplate redisTemplate;
    private final SeckillDlqReplayProperties properties;

    public RedisSeckillDlqReplayBudget(
            StringRedisTemplate redisTemplate,
            SeckillDlqReplayProperties properties) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
    }

    @Override
    public Decision tryAcquire(int permits) {
        if (permits <= 0) {
            throw new IllegalArgumentException("permits must be positive");
        }
        try {
            Long result = redisTemplate.execute(
                    ACQUIRE_SCRIPT,
                    List.of(properties.keyPrefix()),
                    String.valueOf(properties.window().toSeconds()),
                    String.valueOf(properties.permitsPerWindow()),
                    String.valueOf(permits));
            if (result == null) return Decision.UNAVAILABLE;
            return result == 1L ? Decision.ALLOWED : Decision.REJECTED;
        } catch (RuntimeException ex) {
            return Decision.UNAVAILABLE;
        }
    }
}
