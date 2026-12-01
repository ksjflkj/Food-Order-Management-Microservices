package com.foodorder.seckill.service;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.seckill.config.SeckillProperties;
import com.foodorder.seckill.constant.SeckillRedisKeys;
import com.foodorder.seckill.dto.SeckillActivitySnapshot;
import com.foodorder.seckill.entity.SeckillActivity;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.scripting.support.ResourceScriptSource;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Service
public class SeckillActivityCacheService {
    private final StringRedisTemplate redisTemplate;
    private final SeckillProperties properties;
    private final RedisScript<Long> warmUpScript;
    private final RedisScript<String> transitionScript;
    private final RedisScript<String> forceStatusScript;
    private final RedisScript<String> inspectScript;
    private final RedisScript<String> blockMissingStockScript;
    private final Clock clock;

    public enum StatusTransition { OK, ALREADY, MISSING, CONFLICT }
    public enum CacheState { COMPLETE, SNAPSHOT_MISSING_STOCK_PRESENT, SNAPSHOT_PRESENT_STOCK_MISSING, BOTH_MISSING }

    public static final class TerminalCacheFenceException extends RuntimeException {
        public TerminalCacheFenceException(Long activityId) {
            super("Terminal Redis state blocks seckill cache warmup: " + activityId);
        }
    }

    @org.springframework.beans.factory.annotation.Autowired
    public SeckillActivityCacheService(StringRedisTemplate redisTemplate, SeckillProperties properties, Clock clock) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
        this.clock = clock;
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setScriptSource(new ResourceScriptSource(new ClassPathResource("lua/warmup.lua")));
        script.setResultType(Long.class);
        this.warmUpScript = script;
        this.transitionScript = loadStringScript("lua/transition-activity.lua");
        this.forceStatusScript = loadStringScript("lua/force-activity-status.lua");
        this.inspectScript = loadStringScript("lua/inspect-activity.lua");
        this.blockMissingStockScript = loadStringScript("lua/block-missing-stock.lua");
    }

    public SeckillActivityCacheService(StringRedisTemplate redisTemplate, SeckillProperties properties) {
        this(redisTemplate, properties, Clock.systemDefaultZone());
    }

    public void warmUp(SeckillActivity activity) {
        warmUp(activity, "READY");
    }

    public void warmUp(SeckillActivity activity, String status) {
        long saleTtlMillis = Duration.between(
                LocalDateTime.now(clock), activity.getEndTime()).toMillis();
        if (saleTtlMillis <= 0) {
            throw new BusinessException("活动已结束，无需预热");
        }
        long stockTtlMillis = saleTtlMillis + properties.stateRetention().toMillis();
        String reservationStatus = activity.getStockReservationStatus();
        if (!"SUCCESS".equals(reservationStatus)) {
            throw new BusinessException("活动库存预占未成功，不能预热");
        }
        long activityTtlMillis = stockTtlMillis;
        long endTimeMillis = epochMillis(activity.getEndTime());
        Long result = redisTemplate.execute(
                warmUpScript,
                List.of(
                        SeckillRedisKeys.stockKey(activity.getId()),
                        SeckillRedisKeys.activityKey(activity.getId()),
                        SeckillRedisKeys.metricsKey(activity.getId())),
                String.valueOf(activity.getAvailableStock()),
                String.valueOf(stockTtlMillis),
                String.valueOf(activity.getId()),
                String.valueOf(activity.getDishId()),
                String.valueOf(activity.getMerchantId()),
                activity.getSeckillPrice().toPlainString(),
                activity.getStartTime().toString(),
                activity.getEndTime().toString(),
                String.valueOf(activityTtlMillis),
                status,
                value(activity.getMerchantNameSnapshot()),
                value(activity.getDishNameSnapshot()),
                value(activity.getDishImageSnapshot()),
                activity.getOriginalPriceSnapshot() == null
                        ? "" : activity.getOriginalPriceSnapshot().toPlainString(),
                reservationStatus,
                String.valueOf(endTimeMillis));
        if (Long.valueOf(-1L).equals(result)) {
            throw new TerminalCacheFenceException(activity.getId());
        }
        if (Long.valueOf(-2L).equals(result)) {
            throw new BusinessException("活动库存预占未成功，不能预热");
        }
    }

    public SeckillActivitySnapshot find(Long activityId) {
        Map<Object, Object> entries = redisTemplate.opsForHash().entries(
                SeckillRedisKeys.activityKey(activityId));
        if (entries == null || entries.isEmpty()) {
            return null;
        }
        String id = field(entries, "id");
        String dishId = field(entries, "dishId");
        String merchantId = field(entries, "merchantId");
        String price = field(entries, "seckillPrice");
        String startTime = field(entries, "startTime");
        String endTime = field(entries, "endTime");
        String status = field(entries, "status");
        String merchantName = field(entries, "merchantName");
        String dishName = field(entries, "dishName");
        String dishImage = field(entries, "dishImage");
        String originalPrice = field(entries, "originalPrice");
        if (id == null || dishId == null || merchantId == null || price == null
                || startTime == null || endTime == null || status == null) {
            return null;
        }
        try {
            return new SeckillActivitySnapshot(
                    Long.valueOf(id),
                    Long.valueOf(dishId),
                    Long.valueOf(merchantId),
                    new BigDecimal(price),
                    LocalDateTime.parse(startTime),
                    LocalDateTime.parse(endTime),
                    status,
                    merchantName,
                    dishName,
                    dishImage,
                    originalPrice == null ? null : new BigDecimal(originalPrice));
        } catch (RuntimeException ex) {
            return null;
        }
    }

    public StatusTransition transitionStatus(Long activityId, String expected, String target) {
        return parseTransition(redisTemplate.execute(transitionScript,
                List.of(SeckillRedisKeys.activityKey(activityId)), expected, target));
    }

    public StatusTransition forceStatus(Long activityId, String target) {
        return forceStatus(activityId, target, false);
    }

    public StatusTransition restoreStatus(Long activityId, String target) {
        return forceStatus(activityId, target, true);
    }

    private StatusTransition forceStatus(Long activityId, String target, boolean allowTerminalOverride) {
        return parseTransition(redisTemplate.execute(forceStatusScript,
                List.of(SeckillRedisKeys.activityKey(activityId)), target,
                allowTerminalOverride ? "1" : "0"));
    }

    public CacheState inspect(Long activityId) {
        String raw = redisTemplate.execute(inspectScript, List.of(
                SeckillRedisKeys.activityKey(activityId), SeckillRedisKeys.stockKey(activityId)));
        return switch (requireProtocol(raw)) {
            case "1|1" -> CacheState.COMPLETE;
            case "0|1" -> CacheState.SNAPSHOT_MISSING_STOCK_PRESENT;
            case "1|0" -> CacheState.SNAPSHOT_PRESENT_STOCK_MISSING;
            case "0|0" -> CacheState.BOTH_MISSING;
            default -> throw new IllegalStateException("Unexpected Redis cache state response: " + raw);
        };
    }

    public StatusTransition blockMissingStock(SeckillActivity activity) {
        long ttl = Duration.between(LocalDateTime.now(clock), activity.getEndTime())
                .plus(properties.stateRetention()).toMillis();
        if (ttl <= 0) ttl = properties.stateRetention().toMillis();
        String raw = redisTemplate.execute(blockMissingStockScript,
                List.of(SeckillRedisKeys.activityKey(activity.getId())),
                String.valueOf(activity.getId()), String.valueOf(activity.getDishId()),
                String.valueOf(activity.getMerchantId()), activity.getSeckillPrice().toPlainString(),
                activity.getStartTime().toString(), activity.getEndTime().toString(), String.valueOf(ttl),
                String.valueOf(epochMillis(activity.getEndTime())));
        return parseTransition(raw);
    }

    /**
     * 结束时间的 epoch 毫秒表示，供 Lua 侧与 {@code redis.call('TIME')} 做数值比较。
     *
     * <p>区域取自注入的 {@link Clock}（生产为 Asia/Shanghai），与本类其余
     * {@code LocalDateTime.now(clock)} 同源，避免栅栏与 TTL 用两套时区。
     */
    private long epochMillis(LocalDateTime time) {
        return time.atZone(clock.getZone()).toInstant().toEpochMilli();
    }

    private static String field(Map<Object, Object> entries, String name) {
        Object value = entries.get(name);
        if (value == null) return null;
        String text = String.valueOf(value);
        return text.isBlank() ? null : text;
    }

    private static String value(String value) {
        return value == null ? "" : value;
    }
    private static StatusTransition parseTransition(String result) {
        try { return StatusTransition.valueOf(requireProtocol(result)); }
        catch (IllegalArgumentException ex) { throw new IllegalStateException("Unexpected Redis transition response: " + result, ex); }
    }

    private static String requireProtocol(String value) {
        if (value == null || value.isBlank()) throw new IllegalStateException("Empty Redis script response");
        return value;
    }

    private static RedisScript<String> loadStringScript(String path) {
        DefaultRedisScript<String> script = new DefaultRedisScript<>();
        script.setScriptSource(new ResourceScriptSource(new ClassPathResource(path)));
        script.setResultType(String.class);
        return script;
    }
}
