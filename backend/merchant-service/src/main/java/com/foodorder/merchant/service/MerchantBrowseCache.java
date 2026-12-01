package com.foodorder.merchant.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.merchant.config.MerchantBrowseCacheProperties;
import com.foodorder.merchant.vo.UserMerchantDetailVO;
import com.foodorder.merchant.vo.UserMerchantVO;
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
 * 用户端店铺浏览读缓存（cache-aside），模式与 DishBrowseCache 一致：
 *
 * <ul>
 *   <li><b>只加速读，绝不改变正确性</b>：所有 Redis 操作失败一律吞掉并按未命中处理，
 *       读路径自动回源 DB——Redis 宕机时浏览行为与引入缓存前完全一致；</li>
 *   <li><b>空值墓碑</b>：不存在/已下线的 merchantId 写入哨兵值（短 TTL），挡住恶意
 *       遍历 merchantId 对 DB 的持续回源；</li>
 *   <li><b>只缓存无筛选首页</b>：带店名模糊搜索的分页参数组合无限，只对
 *       「current=1、size=10、无 shopName」这一个热 key 做短缓存；</li>
 *   <li><b>主动失效在事务提交后执行</b>：提交前删除缓存，并发读会立即用旧数据回填。</li>
 * </ul>
 *
 * <p>已知取舍：详情 VO 携带 rating/isOpen，但评审推送（updateRating）与开关店
 * （toggleOpen）都不主动失效——展示延迟上限即 detailTtl（默认 60s）；列表的排序与
 * 新店上榜同样由 firstPageTtl 兜底。改店资料/审核通过才主动失效详情。
 */
@Slf4j
@Component
public class MerchantBrowseCache {
    /** 坐标随详情一起缓存，升级版本避免读取旧格式或让旧实例覆盖新位置。 */
    static final String DETAIL_KEY_PREFIX = "merchant:detail:v2:";
    static final String FIRST_PAGE_KEY = "merchant:page:v1:first";
    static final String MISSING_TOMBSTONE = "ABSENT";

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final MerchantBrowseCacheProperties properties;

    public MerchantBrowseCache(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            MerchantBrowseCacheProperties properties) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public sealed interface DetailLookup {
        record Hit(UserMerchantDetailVO detail) implements DetailLookup { }

        /** 墓碑命中：缓存确认该商家不存在/已下线，无需回源。 */
        record Absent() implements DetailLookup { }

        record Miss() implements DetailLookup { }
    }

    public sealed interface FirstPageLookup {
        record Hit(FirstPage page) implements FirstPageLookup { }

        record Miss() implements FirstPageLookup { }
    }

    /** 首页缓存值：只存还原分页所需的 total + 记录列表。 */
    public record FirstPage(long total, List<UserMerchantVO> records) {
    }

    public DetailLookup loadDetail(Long merchantId) {
        if (!properties.enabled() || merchantId == null) return new DetailLookup.Miss();
        try {
            String json = redisTemplate.opsForValue().get(DETAIL_KEY_PREFIX + merchantId);
            if (!StringUtils.hasText(json)) return new DetailLookup.Miss();
            if (MISSING_TOMBSTONE.equals(json)) return new DetailLookup.Absent();
            return new DetailLookup.Hit(objectMapper.readValue(json, UserMerchantDetailVO.class));
        } catch (RuntimeException | JsonProcessingException failure) {
            log.debug("店铺详情缓存读取失败，回源数据库: merchantId={}, type={}",
                    merchantId, failure.getClass().getSimpleName());
            return new DetailLookup.Miss();
        }
    }

    public void storeDetail(Long merchantId, UserMerchantDetailVO detail) {
        if (!properties.enabled() || merchantId == null) return;
        try {
            redisTemplate.opsForValue().set(
                    DETAIL_KEY_PREFIX + merchantId,
                    objectMapper.writeValueAsString(detail),
                    withJitter(properties.detailTtl()));
        } catch (RuntimeException | JsonProcessingException failure) {
            log.debug("店铺详情缓存写入失败，跳过: merchantId={}, type={}",
                    merchantId, failure.getClass().getSimpleName());
        }
    }

    public void storeMissingDetail(Long merchantId) {
        if (!properties.enabled() || merchantId == null) return;
        try {
            redisTemplate.opsForValue().set(
                    DETAIL_KEY_PREFIX + merchantId,
                    MISSING_TOMBSTONE,
                    withJitter(properties.missingTtl()));
        } catch (RuntimeException failure) {
            log.debug("店铺空值墓碑写入失败，跳过: merchantId={}", merchantId);
        }
    }

    /** 改店资料/审核通过后失效详情；无事务时立即执行。 */
    public void evictDetail(Long merchantId) {
        if (!properties.enabled() || merchantId == null) return;
        evictAfterCommit(() -> deleteQuietly(DETAIL_KEY_PREFIX + merchantId));
    }

    public FirstPageLookup loadFirstPage() {
        if (!properties.enabled()) return new FirstPageLookup.Miss();
        try {
            String json = redisTemplate.opsForValue().get(FIRST_PAGE_KEY);
            if (!StringUtils.hasText(json)) return new FirstPageLookup.Miss();
            return new FirstPageLookup.Hit(objectMapper.readValue(json, FirstPage.class));
        } catch (RuntimeException | JsonProcessingException failure) {
            log.debug("首页店铺缓存读取失败，回源数据库: type={}", failure.getClass().getSimpleName());
            return new FirstPageLookup.Miss();
        }
    }

    public void storeFirstPage(FirstPage page) {
        if (!properties.enabled() || page == null) return;
        try {
            redisTemplate.opsForValue().set(
                    FIRST_PAGE_KEY,
                    objectMapper.writeValueAsString(page),
                    withJitter(properties.firstPageTtl()));
        } catch (RuntimeException | JsonProcessingException failure) {
            log.debug("首页店铺缓存写入失败，跳过: type={}", failure.getClass().getSimpleName());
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
