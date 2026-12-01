package com.foodorder.marketing.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.marketing.config.ActivityCacheProperties;
import com.foodorder.marketing.vo.ActivityVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 活动读缓存（cache-aside），模式与 product 的 DishBrowseCache 一致：
 *
 * <ul>
 *   <li><b>只加速读，绝不改变正确性</b>：所有 Redis 操作失败一律吞掉并按未命中处理，
 *       读路径自动回源 DB——Redis 宕机时活动查询与折扣计算行为与引入缓存前完全一致；</li>
 *   <li><b>平台/商家两层 key</b>：商家维度的查询 = 平台活动 + 本商家活动两部分合并，
 *       拆两层后平台活动变更只需失效平台 key，不必清掉全部商家 key；</li>
 *   <li><b>空列表是有效值</b>：没有活动的商家直接缓存空列表（短 TTL），
 *       防止空结果反复回源——列表查询不存在「穿透墓碑」的需求；</li>
 *   <li><b>主动失效在事务提交后执行</b>：提交前删除缓存，并发读会立即用旧数据回填。</li>
 * </ul>
 *
 * <p>已知取舍：活动的时间窗（startTime/endTime）随时间自然推移，缓存快照不会自己过期——
 * 调用方读缓存后必须按当前时间重新过滤（见 ActivityServiceImpl 的读侧过滤），
 * 否则已结束的活动会继续参与折扣计算。TTL 内新建/修改的活动靠写路径主动失效生效；
 * 失效丢失（如 Redis 抖动）时最长 ttl 内仍可能读取旧配置，因此 TTL 刻意保持较短。
 */
@Slf4j
@Component
public class ActivityCache {
    /** v2 前缀：冷查询已改为有界快照，避免复用旧的无界列表。 */
    static final String PLATFORM_KEY = "marketing:activity:v2:platform";
    static final String MERCHANT_KEY_PREFIX = "marketing:activity:v2:merchant:";

    private static final TypeReference<List<ActivityVO>> ACTIVITY_LIST_TYPE = new TypeReference<>() {
    };

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final ActivityCacheProperties properties;

    public ActivityCache(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            ActivityCacheProperties properties) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public sealed interface Lookup {
        record Hit(List<ActivityVO> activities) implements Lookup { }

        record Miss() implements Lookup { }
    }

    public Lookup loadPlatform() {
        return load(PLATFORM_KEY);
    }

    public Lookup loadMerchant(Long merchantId) {
        if (merchantId == null) return new Lookup.Miss();
        return load(MERCHANT_KEY_PREFIX + merchantId);
    }

    public void storePlatform(List<ActivityVO> activities) {
        store(PLATFORM_KEY, activities);
    }

    public void storeMerchant(Long merchantId, List<ActivityVO> activities) {
        if (merchantId == null) return;
        store(MERCHANT_KEY_PREFIX + merchantId, activities);
    }

    /** 平台活动（merchantId 为空）变更后失效。 */
    public void evictPlatform() {
        if (!properties.enabled()) return;
        evictAfterCommit(() -> deleteQuietly(PLATFORM_KEY));
    }

    /** 商家专属活动变更后失效；merchantId 为空表示平台活动，转失效平台 key。 */
    public void evictMerchant(Long merchantId) {
        if (!properties.enabled()) return;
        if (merchantId == null) {
            evictPlatform();
            return;
        }
        evictAfterCommit(() -> deleteQuietly(MERCHANT_KEY_PREFIX + merchantId));
    }

    private Lookup load(String key) {
        if (!properties.enabled()) return new Lookup.Miss();
        try {
            String json = redisTemplate.opsForValue().get(key);
            if (!StringUtils.hasText(json)) return new Lookup.Miss();
            return new Lookup.Hit(objectMapper.readValue(json, ACTIVITY_LIST_TYPE));
        } catch (RuntimeException | JsonProcessingException failure) {
            log.debug("活动缓存读取失败，回源数据库: key={}, type={}",
                    key, failure.getClass().getSimpleName());
            return new Lookup.Miss();
        }
    }

    private void store(String key, List<ActivityVO> activities) {
        if (!properties.enabled()) return;
        try {
            redisTemplate.opsForValue().set(
                    key,
                    objectMapper.writeValueAsString(activities == null ? List.of() : activities),
                    withJitter(properties.ttl()));
        } catch (RuntimeException | JsonProcessingException failure) {
            log.debug("活动缓存写入失败，跳过: key={}, type={}",
                    key, failure.getClass().getSimpleName());
        }
    }

    private void evictAfterCommit(Runnable eviction) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    eviction.run();
                }
            });
            return;
        }
        eviction.run();
    }

    private void deleteQuietly(String key) {
        try {
            redisTemplate.delete(key);
        } catch (RuntimeException failure) {
            log.debug("缓存失效失败（TTL 兜底）: key={}, type={}",
                    key, failure.getClass().getSimpleName());
        }
    }

    private Duration withJitter(Duration base) {
        long jitterMillis = properties.ttlJitter().toMillis();
        if (jitterMillis <= 0) return base;
        return base.plusMillis(ThreadLocalRandom.current().nextLong(jitterMillis));
    }
}
