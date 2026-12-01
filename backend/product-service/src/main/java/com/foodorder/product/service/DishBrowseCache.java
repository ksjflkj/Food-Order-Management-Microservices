package com.foodorder.product.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.product.config.DishCacheProperties;
import com.foodorder.product.vo.UserDishListVO;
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
 * 用户侧菜品读缓存（cache-aside）。设计约束：
 *
 * <ul>
 *   <li><b>只加速读，绝不改变正确性</b>：所有 Redis 操作失败一律吞掉并按未命中处理，
 *       读路径自动回源 DB——Redis 宕机时浏览行为与引入缓存前完全一致；</li>
 *   <li><b>空值墓碑</b>：不存在/已下架的 dishId 写入哨兵值（短 TTL），挡住恶意遍历
 *       dishId 对 DB 的持续回源（缓存穿透）；</li>
 *   <li><b>TTL 随机抖动</b>：批量写入的 key 不会同时过期，避免回源惊群（缓存雪崩）；</li>
 *   <li><b>主动失效在事务提交后执行</b>：提交前删除缓存，并发读会立即用旧数据回填，
 *       旧值会活到 TTL 结束；afterCommit 再删才能保证删除的是提交后的世界。</li>
 * </ul>
 *
 * <p>已知取舍：下单扣减库存（InternalDishQueryService 的原子 UPDATE）不失效本缓存——
 * 那是下单热路径，为展示性库存加一次 Redis DEL 得不偿失；库存展示的 staleness 上限
 * 即 menuTtl/detailTtl（默认 30s/60s），真实可售量永远由 DB 条件 UPDATE 保证。
 */
@Slf4j
@Component
public class DishBrowseCache {
    /** v2 前缀：菜单响应增加服务端上限，避免旧无界结果继续命中。 */
    static final String MENU_KEY_PREFIX = "product:menu:v2:";
    static final String DISH_KEY_PREFIX = "product:dish:v1:";
    static final String MISSING_TOMBSTONE = "ABSENT";

    private static final TypeReference<List<UserDishListVO>> MENU_TYPE = new TypeReference<>() {
    };

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final DishCacheProperties properties;

    public DishBrowseCache(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            DishCacheProperties properties) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public sealed interface MenuLookup {
        record Hit(List<UserDishListVO> dishes) implements MenuLookup { }

        record Miss() implements MenuLookup { }
    }

    public sealed interface DishLookup {
        record Hit(UserDishListVO dish) implements DishLookup { }

        /** 墓碑命中：缓存确认该菜品不存在/已下架，无需回源。 */
        record Absent() implements DishLookup { }

        record Miss() implements DishLookup { }
    }

    public MenuLookup loadMenu(Long merchantId) {
        if (!properties.enabled()) return new MenuLookup.Miss();
        try {
            String json = redisTemplate.opsForValue().get(MENU_KEY_PREFIX + merchantId);
            if (!StringUtils.hasText(json)) return new MenuLookup.Miss();
            return new MenuLookup.Hit(objectMapper.readValue(json, MENU_TYPE));
        } catch (RuntimeException | com.fasterxml.jackson.core.JsonProcessingException failure) {
            log.debug("菜单缓存读取失败，回源数据库: merchantId={}, type={}",
                    merchantId, failure.getClass().getSimpleName());
            return new MenuLookup.Miss();
        }
    }

    public void storeMenu(Long merchantId, List<UserDishListVO> dishes) {
        if (!properties.enabled()) return;
        try {
            redisTemplate.opsForValue().set(
                    MENU_KEY_PREFIX + merchantId,
                    objectMapper.writeValueAsString(dishes),
                    withJitter(properties.menuTtl()));
        } catch (RuntimeException | com.fasterxml.jackson.core.JsonProcessingException failure) {
            log.debug("菜单缓存写入失败，跳过: merchantId={}, type={}",
                    merchantId, failure.getClass().getSimpleName());
        }
    }

    public DishLookup loadDish(Long dishId) {
        if (!properties.enabled()) return new DishLookup.Miss();
        try {
            String json = redisTemplate.opsForValue().get(DISH_KEY_PREFIX + dishId);
            if (!StringUtils.hasText(json)) return new DishLookup.Miss();
            if (MISSING_TOMBSTONE.equals(json)) return new DishLookup.Absent();
            return new DishLookup.Hit(objectMapper.readValue(json, UserDishListVO.class));
        } catch (RuntimeException | com.fasterxml.jackson.core.JsonProcessingException failure) {
            log.debug("菜品缓存读取失败，回源数据库: dishId={}, type={}",
                    dishId, failure.getClass().getSimpleName());
            return new DishLookup.Miss();
        }
    }

    public void storeDish(Long dishId, UserDishListVO dish) {
        if (!properties.enabled()) return;
        try {
            redisTemplate.opsForValue().set(
                    DISH_KEY_PREFIX + dishId,
                    objectMapper.writeValueAsString(dish),
                    withJitter(properties.detailTtl()));
        } catch (RuntimeException | com.fasterxml.jackson.core.JsonProcessingException failure) {
            log.debug("菜品缓存写入失败，跳过: dishId={}, type={}",
                    dishId, failure.getClass().getSimpleName());
        }
    }

    public void storeMissingDish(Long dishId) {
        if (!properties.enabled()) return;
        try {
            redisTemplate.opsForValue().set(
                    DISH_KEY_PREFIX + dishId,
                    MISSING_TOMBSTONE,
                    withJitter(properties.missingTtl()));
        } catch (RuntimeException failure) {
            log.debug("菜品空值墓碑写入失败，跳过: dishId={}", dishId);
        }
    }

    /** 菜品变更（含上下架/改价/调库存/改规格）：失效详情与所属商家菜单。 */
    public void evictDish(Long merchantId, Long dishId) {
        if (!properties.enabled()) return;
        evictAfterCommit(() -> {
            deleteQuietly(DISH_KEY_PREFIX + dishId);
            deleteQuietly(MENU_KEY_PREFIX + merchantId);
        });
    }

    /** 分类增删改名：分类名嵌在菜单 VO 里，失效整份菜单即可。 */
    public void evictMenu(Long merchantId) {
        if (!properties.enabled()) return;
        evictAfterCommit(() -> deleteQuietly(MENU_KEY_PREFIX + merchantId));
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
