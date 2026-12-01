package com.foodorder.merchant.service.impl;

import com.foodorder.common.exception.BusinessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import java.util.List;

@Component
public class MerchantChatRateLimiter {
    private static final DefaultRedisScript<Long> LIMIT =
            new DefaultRedisScript<>(
                    """
            for i,key in ipairs(KEYS) do
              if tonumber(redis.call('GET',key) or '0') >= tonumber(ARGV[i+1]) then return 0 end
            end
            for i,key in ipairs(KEYS) do
              local n=redis.call('INCR',key)
              if n==1 then redis.call('PEXPIRE',key,ARGV[1]) end
            end
            return 1
            """,
                    Long.class);
    private final StringRedisTemplate redis;

    public MerchantChatRateLimiter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void acquire(long actor, long merchant, boolean create) {
        String prefix = "foodorder:{merchant-chat}:" + (create ? "create:" : "send:");
        Long allowed;
        try {
            allowed =
                    redis.execute(
                            LIMIT,
                            List.of(
                                    prefix + "actor:" + actor,
                                    prefix + "shop:" + merchant,
                                    prefix + "global"),
                            create ? "60000" : "10000",
                            create ? "10" : "20",
                            create ? "60" : "100",
                            create ? "120" : "200");
        } catch (RuntimeException ex) {
            throw new BusinessException(503, "聊天限流服务暂不可用，已有消息仍可查阅");
        }
        if (!Long.valueOf(1).equals(allowed)) throw new BusinessException(429, "咨询或发送较频繁，请稍后重试");
    }
}
