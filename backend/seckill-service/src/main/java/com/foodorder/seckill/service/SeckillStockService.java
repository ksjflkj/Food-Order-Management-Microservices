package com.foodorder.seckill.service;

import com.foodorder.seckill.config.SeckillProperties;
import com.foodorder.seckill.constant.SeckillRedisKeys;
import com.foodorder.seckill.dto.SeckillResultRecord;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.scripting.support.ResourceScriptSource;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

/**
 * 秒杀库存预扣服务：加载并执行 Lua 原子脚本。
 *
 * <p>预扣发生在 Redis 内，单线程原子执行，杜绝"检查库存-扣减"之间的并发窗口，
 * 从根上防超卖与一人多单。DB 只在 MQ 消费阶段兜底对账，不参与抢购热路径。
 */
@Service
public class SeckillStockService {
    public record OperationalData(
            Long availableStock,
            long reservationCount,
            long successCount,
            long failedCount) { }
    private final StringRedisTemplate redisTemplate;
    private final Duration resultTtl;
    private final Duration stateRetention;
    private final Duration cancellationCooldown;
    private final int maxCancellationRebuys;
    private final RedisScript<String> reserveScript;
    private final RedisScript<Long> completeScript;
    private final RedisScript<Long> compensateScript;
    private final RedisScript<String> cancelScript;
    private final RedisScript<Long> permanentReleaseScript;
    private final RedisScript<Long> reconcilePendingScript;

    public SeckillStockService(StringRedisTemplate redisTemplate, SeckillProperties properties) {
        this.redisTemplate = redisTemplate;
        this.resultTtl = properties.resultTtl();
        this.stateRetention = properties.stateRetention();
        this.cancellationCooldown = properties.cancellationCooldown();
        this.maxCancellationRebuys = properties.maxCancellationRebuys();
        this.reserveScript = loadScript("lua/reserve.lua", String.class);
        this.completeScript = loadScript("lua/complete.lua", Long.class);
        this.compensateScript = loadScript("lua/compensate.lua", Long.class);
        this.cancelScript = loadScript("lua/cancel.lua", String.class);
        this.permanentReleaseScript = loadScript("lua/permanent-release.lua", Long.class);
        this.reconcilePendingScript = loadScript("lua/reconcile-pending.lua", Long.class);
    }

    public SeckillReservationResult reserve(
            Long activityId,
            Long userId,
            String seckillNo,
            int quantity,
            Duration buyersTtl) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("quantity must be positive");
        }
        if (buyersTtl == null || buyersTtl.isZero() || buyersTtl.isNegative()) {
            throw new IllegalArgumentException("buyersTtl must be positive");
        }
        String result = redisTemplate.execute(
                reserveScript,
                List.of(
                        SeckillRedisKeys.stockKey(activityId),
                        SeckillRedisKeys.buyersKey(activityId),
                        SeckillRedisKeys.resultKey(activityId, seckillNo),
                        SeckillRedisKeys.activityKey(activityId),
                        SeckillRedisKeys.metricsKey(activityId),
                        SeckillRedisKeys.cancellationCountsKey(activityId),
                        SeckillRedisKeys.cancellationCooldownKey(activityId, userId),
                        SeckillRedisKeys.blockedBuyersKey(activityId)),
                String.valueOf(userId),
                seckillNo,
                String.valueOf(quantity),
                String.valueOf(buyersTtl.toMillis()),
                String.valueOf(activityId),
                String.valueOf(Math.max(buyersTtl.toMillis(), resultTtl.toMillis())),
                String.valueOf(maxCancellationRebuys));
        return SeckillReservationResult.parse(result);
    }

    public SeckillCancellationResult cancelAndRestore(
            Long activityId,
            Long userId,
            String seckillNo,
            int quantity,
            LocalDateTime now) {
        requireReleaseIdentity(activityId, userId, seckillNo, quantity, now);
        long retentionMillis = Math.max(stateRetention.toMillis(), resultTtl.toMillis());
        LocalDateTime cooldownUntil = now.plus(cancellationCooldown).withNano(0);
        String result = redisTemplate.execute(
                cancelScript,
                List.of(
                        SeckillRedisKeys.stockKey(activityId),
                        SeckillRedisKeys.buyersKey(activityId),
                        SeckillRedisKeys.resultKey(activityId, seckillNo),
                        SeckillRedisKeys.activityKey(activityId),
                        SeckillRedisKeys.cancellationCountsKey(activityId),
                        SeckillRedisKeys.cancellationCooldownKey(activityId, userId),
                        SeckillRedisKeys.releaseMarkerKey(activityId, seckillNo),
                        SeckillRedisKeys.blockedBuyersKey(activityId)),
                String.valueOf(userId),
                seckillNo,
                String.valueOf(quantity),
                String.valueOf(activityId),
                String.valueOf(retentionMillis),
                String.valueOf(cancellationCooldown.toMillis()),
                String.valueOf(maxCancellationRebuys),
                cooldownUntil.toString());
        return SeckillCancellationResult.parse(result);
    }

    public void markPermanentRelease(
            Long activityId,
            Long userId,
            String seckillNo,
            int quantity,
            LocalDateTime now) {
        requireReleaseIdentity(activityId, userId, seckillNo, quantity, now);
        long retentionMillis = Math.max(stateRetention.toMillis(), resultTtl.toMillis());
        Long result = redisTemplate.execute(
                permanentReleaseScript,
                List.of(
                        SeckillRedisKeys.buyersKey(activityId),
                        SeckillRedisKeys.resultKey(activityId, seckillNo),
                        SeckillRedisKeys.cancellationCooldownKey(activityId, userId),
                        SeckillRedisKeys.blockedBuyersKey(activityId),
                        SeckillRedisKeys.releaseMarkerKey(activityId, seckillNo)),
                String.valueOf(userId),
                seckillNo,
                String.valueOf(quantity),
                String.valueOf(activityId),
                String.valueOf(retentionMillis));
        if (result == null || result < 0L) {
            throw new IllegalStateException("秒杀永久释放 Redis 状态冲突");
        }
    }

    public SeckillResultRecord findResult(Long activityId, String seckillNo) {
        Map<Object, Object> entries = redisTemplate.opsForHash().entries(
                SeckillRedisKeys.resultKey(activityId, seckillNo));
        if (entries == null || entries.isEmpty()) {
            return null;
        }
        return new SeckillResultRecord(
                seckillNo,
                asLong(entries.get("activityId")),
                asLong(entries.get("userId")),
                asString(entries.get("status")),
                asString(entries.get("message")),
                asLong(entries.get("orderId")),
                asString(entries.get("orderNo")),
                asLocalDateTime(entries.get("expireTime")));
    }

    public String findResultStatus(Long activityId, String seckillNo) {
        Object status = redisTemplate.opsForHash().get(
                SeckillRedisKeys.resultKey(activityId, seckillNo),
                "status");
        return asString(status);
    }

    public void invalidateResult(Long activityId, String seckillNo) {
        if (activityId == null || activityId <= 0
                || seckillNo == null || seckillNo.isBlank()) {
            throw new IllegalArgumentException("invalid seckill result identity");
        }
        redisTemplate.delete(SeckillRedisKeys.resultKey(activityId, seckillNo));
    }

    public boolean markSuccess(
            Long activityId,
            Long userId,
            String seckillNo,
            int quantity,
            Long orderId,
            String orderNo,
            LocalDateTime expireTime) {
        if (orderId == null || orderId <= 0
                || orderNo == null || orderNo.isBlank()
                || expireTime == null) {
            throw new IllegalArgumentException("payable order fields must be complete");
        }
        Long result = redisTemplate.execute(
                completeScript,
                List.of(
                        SeckillRedisKeys.stockKey(activityId),
                        SeckillRedisKeys.buyersKey(activityId),
                        SeckillRedisKeys.resultKey(activityId, seckillNo),
                        SeckillRedisKeys.metricsKey(activityId)),
                String.valueOf(userId),
                seckillNo,
                String.valueOf(quantity),
                String.valueOf(activityId),
                String.valueOf(resultTtl.toMillis()),
                String.valueOf(orderId),
                orderNo,
                expireTime.withNano(0).toString());
        return result != null && result > 0L;
    }

    /**
     * 置失败并归还 Redis 预扣库存。用于 DB 未扣减成功的失败（消息校验不通过、重试耗尽等）：
     * 预扣白占了一份从未落库的库存，必须还回去。
     */
    public SeckillCompensationOutcome failAndRestore(
            Long activityId,
            Long userId,
            String seckillNo,
            int quantity,
            String message) {
        return fail(activityId, userId, seckillNo, quantity, message, true);
    }

    /**
     * 置失败但<b>不</b>归还 Redis 预扣库存。用于 DB 兜底扣减被拒（库存不足 / 终态栅栏已关）：
     * 此时 DB 侧库存并未减少，归还等于凭空造出一份 DB 不承认的可售量 ——
     * 之后每个买家都会被 Redis 放行、到 DB 再失败，而每次失败又归还一份，漂移越滚越大。
     * 不归还即让 Redis 向 DB 的真实余量收敛，买家占位仍会释放（不会永久卡在"排队中"）。
     */
    public SeckillCompensationOutcome failWithoutRestoringStock(
            Long activityId,
            Long userId,
            String seckillNo,
            int quantity,
            String message) {
        return fail(activityId, userId, seckillNo, quantity, message, false);
    }

    private SeckillCompensationOutcome fail(
            Long activityId,
            Long userId,
            String seckillNo,
            int quantity,
            String message,
            boolean restoreStock) {
        Long result = redisTemplate.execute(
                compensateScript,
                List.of(
                        SeckillRedisKeys.stockKey(activityId),
                        SeckillRedisKeys.buyersKey(activityId),
                        SeckillRedisKeys.resultKey(activityId, seckillNo),
                        SeckillRedisKeys.metricsKey(activityId)),
                String.valueOf(userId),
                seckillNo,
                String.valueOf(quantity),
                message,
                restoreStock ? "1" : "0");
        if (Long.valueOf(1L).equals(result)) {
            return SeckillCompensationOutcome.APPLIED;
        }
        if (Long.valueOf(0L).equals(result)) {
            return SeckillCompensationOutcome.ALREADY_FAILED;
        }
        if (Long.valueOf(2L).equals(result)) {
            return SeckillCompensationOutcome.ALREADY_SUCCESS;
        }
        return SeckillCompensationOutcome.UNRESOLVED;
    }

    /** 读取当前 Redis 剩余库存，用于对账 / 展示。key 不存在返回 null。 */
    public Long currentStock(Long activityId) {
        String value = redisTemplate.opsForValue().get(SeckillRedisKeys.stockKey(activityId));
        return value == null ? null : Long.valueOf(value);
    }

    /**
     * 对账收敛卡死的未决预留：result 已过期且无 terminal 标记、DLQ 重试已耗尽时，
     * 预留永远无法到达终态，未售释放被永久阻塞。按「失败并归还库存」收敛——
     * 这些预留从未落库成订单，DB 侧从未扣减，归还是安全的（详见 reconcile-pending.lua 注释）。
     *
     * <p>CAS 语义：metrics 的 reservationCount/failedCount 与调用方读取时不一致即放弃，
     * 与迟到的补偿/完成并发时等下一轮扫描重算。返回是否已应用收敛。
     */
    public boolean reconcilePendingReservations(
            Long activityId,
            long expectedReservationCount,
            long expectedFailedCount,
            long pending) {
        if (activityId == null || activityId <= 0 || pending <= 0) {
            throw new IllegalArgumentException("invalid pending reconciliation arguments");
        }
        Long result = redisTemplate.execute(
                reconcilePendingScript,
                List.of(SeckillRedisKeys.metricsKey(activityId), SeckillRedisKeys.stockKey(activityId)),
                String.valueOf(expectedReservationCount),
                String.valueOf(expectedFailedCount),
                String.valueOf(pending),
                "1");
        return Long.valueOf(1L).equals(result);
    }

    public SeckillMetrics currentMetrics(Long activityId) {
        Map<Object, Object> values = redisTemplate.opsForHash().entries(SeckillRedisKeys.metricsKey(activityId));
        if (values == null || values.isEmpty()) return SeckillMetrics.ZERO;
        return new SeckillMetrics(
                asLongOrZero(values.get("reservationCount")),
                asLongOrZero(values.get("successCount")),
                asLongOrZero(values.get("failedCount")));
    }

    public boolean metricsExists(Long activityId) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(SeckillRedisKeys.metricsKey(activityId)));
    }

    public Map<Long, OperationalData> currentOperationalData(List<Long> activityIds) {
        if (activityIds == null || activityIds.isEmpty()) return Map.of();
        List<Object> values = redisTemplate.executePipelined(new SessionCallback<>() {
            @Override
            @SuppressWarnings({"rawtypes", "unchecked"})
            public Object execute(RedisOperations operations) {
                for (Long id : activityIds) {
                    operations.opsForValue().get(SeckillRedisKeys.stockKey(id));
                    operations.opsForHash().get(SeckillRedisKeys.metricsKey(id), "reservationCount");
                    operations.opsForHash().get(SeckillRedisKeys.metricsKey(id), "successCount");
                    operations.opsForHash().get(SeckillRedisKeys.metricsKey(id), "failedCount");
                }
                return null;
            }
        });
        Map<Long, OperationalData> result = new LinkedHashMap<>();
        for (int index = 0; index < activityIds.size(); index++) {
            int offset = index * 4;
            result.put(activityIds.get(index), new OperationalData(
                    asLong(values.get(offset)), asLongOrZero(values.get(offset + 1)),
                    asLongOrZero(values.get(offset + 2)),
                    asLongOrZero(values.get(offset + 3))));
        }
        return result;
    }

    private static long asLongOrZero(Object value) {
        Long parsed = asLong(value);
        return parsed == null ? 0L : parsed;
    }

    private static String asString(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static Long asLong(Object value) {
        String stringValue = asString(value);
        return stringValue == null ? null : Long.valueOf(stringValue);
    }

    private static LocalDateTime asLocalDateTime(Object value) {
        String stringValue = asString(value);
        if (stringValue == null || stringValue.isBlank()) return null;
        try {
            return LocalDateTime.parse(stringValue).withNano(0);
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    private static void requireReleaseIdentity(
            Long activityId, Long userId, String seckillNo,
            int quantity, LocalDateTime now) {
        if (activityId == null || activityId <= 0
                || userId == null || userId <= 0
                || seckillNo == null || seckillNo.isBlank()
                || quantity <= 0 || now == null) {
            throw new IllegalArgumentException("invalid seckill release identity");
        }
    }

    private static <T> RedisScript<T> loadScript(String path, Class<T> resultType) {
        DefaultRedisScript<T> script = new DefaultRedisScript<>();
        script.setScriptSource(new ResourceScriptSource(new ClassPathResource(path)));
        script.setResultType(resultType);
        return script;
    }
}
