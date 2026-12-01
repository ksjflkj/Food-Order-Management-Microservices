package com.foodorder.review.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.review.config.MerchantReviewCacheProperties;
import com.foodorder.review.vo.ReviewVO;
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
 * 店铺评价列表读缓存（cache-aside），模式与 product 的 DishBrowseCache 一致：
 *
 * <ul>
 *   <li><b>只加速读，绝不改变正确性</b>：所有 Redis 操作失败一律吞掉并按未命中处理，
 *       读路径自动回源 DB——Redis 宕机时评价列表行为与引入缓存前完全一致；</li>
 *   <li><b>缓存 enrich 后的完整 VO</b>：命中时连店名/昵称两次跨服务 RPC 一起省掉，
 *       代价是昵称/店名变更在列表里的展示延迟（上限即 ttl，本就是展示性快照）；</li>
 *   <li><b>空列表是有效值</b>：没有评价的店铺直接缓存空列表（短 TTL），
 *       无评价的店铺页不再反复回源——列表查询无需穿透墓碑；</li>
 *   <li><b>主动失效在事务提交后执行</b>：发评/屏蔽/回复/追评四个写路径全部
 *       @Transactional，afterCommit 再删才能保证删除的是提交后的世界。</li>
 * </ul>
 *
 * <p>已知取舍：「我的评价」「管理端分页」带筛选参数组合无限，不缓存；助手洞察
 * （insights）是实时聚合，走独立路径不受影响。
 */
@Slf4j
@Component
public class MerchantReviewCache {
    /** v2 前缀：公开列表增加服务端上限，避免读取旧版本的无界缓存值。 */
    static final String KEY_PREFIX = "review:merchant:v2:";

    private static final TypeReference<List<ReviewVO>> REVIEW_LIST_TYPE = new TypeReference<>() {
    };

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final MerchantReviewCacheProperties properties;

    public MerchantReviewCache(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            MerchantReviewCacheProperties properties) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public sealed interface Lookup {
        record Hit(List<ReviewVO> reviews) implements Lookup { }

        record Miss() implements Lookup { }
    }

    public Lookup load(Long merchantId) {
        if (!properties.enabled() || merchantId == null) return new Lookup.Miss();
        try {
            String json = redisTemplate.opsForValue().get(KEY_PREFIX + merchantId);
            if (!StringUtils.hasText(json)) return new Lookup.Miss();
            return new Lookup.Hit(objectMapper.readValue(json, REVIEW_LIST_TYPE));
        } catch (RuntimeException | JsonProcessingException failure) {
            log.debug("店铺评价缓存读取失败，回源数据库: merchantId={}, type={}",
                    merchantId, failure.getClass().getSimpleName());
            return new Lookup.Miss();
        }
    }

    public void store(Long merchantId, List<ReviewVO> reviews) {
        if (!properties.enabled() || merchantId == null) return;
        try {
            redisTemplate.opsForValue().set(
                    KEY_PREFIX + merchantId,
                    objectMapper.writeValueAsString(reviews == null ? List.of() : reviews),
                    withJitter(properties.ttl()));
        } catch (RuntimeException | JsonProcessingException failure) {
            log.debug("店铺评价缓存写入失败，跳过: merchantId={}, type={}",
                    merchantId, failure.getClass().getSimpleName());
        }
    }

    /** 发评/屏蔽/回复/追评提交后失效；无事务时立即执行。 */
    public void evict(Long merchantId) {
        if (!properties.enabled() || merchantId == null) return;
        evictAfterCommit(() -> deleteQuietly(KEY_PREFIX + merchantId));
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
