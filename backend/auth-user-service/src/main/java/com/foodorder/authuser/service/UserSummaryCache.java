package com.foodorder.authuser.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.authuser.config.UserSummaryCacheProperties;
import com.foodorder.authuser.vo.UserSummaryVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.RedisStringCommands;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.types.Expiration;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 用户摘要读缓存（cache-aside），模式与 product 的 DishBrowseCache 一致：
 *
 * <ul>
 *   <li><b>只加速读，绝不改变正确性</b>：所有 Redis 操作失败一律吞掉并按未命中处理，
 *       读路径自动回源 DB——Redis 宕机时摘要接口行为与引入缓存前完全一致；</li>
 *   <li><b>空值墓碑</b>：不存在的 userId 写入哨兵值（短 TTL），挡住恶意遍历 userId
 *       对 DB 的持续回源（缓存穿透）；</li>
 *   <li><b>TTL 随机抖动</b>：列表页批量写入的 key 不会同时过期，避免回源惊群；</li>
 *   <li><b>主动失效在事务提交后执行</b>：提交前删除缓存，并发读会立即用旧数据回填，
 *       旧值会活到 TTL 结束；afterCommit 再删才能保证删除的是提交后的世界。</li>
 * </ul>
 *
 * <p>已知取舍：摘要只含 id/username/nickname/avatar，改资料（updateUserInfo）与注册
 * （清墓碑）是仅有的两个失效点；提权/换绑/改密不改摘要字段，无需失效。昵称/头像
 * 变更后最长 ttl 内其他服务读到旧值——展示性数据，可接受。
 */
@Slf4j
@Component
public class UserSummaryCache {
    /** v1 前缀：VO 结构变化时递增，避免旧格式反序列化失败。 */
    static final String KEY_PREFIX = "auth:user-summary:v1:";
    static final String MISSING_TOMBSTONE = "ABSENT";

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final UserSummaryCacheProperties properties;

    public UserSummaryCache(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            UserSummaryCacheProperties properties) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public sealed interface Lookup {
        record Hit(UserSummaryVO user) implements Lookup { }

        /** 墓碑命中：缓存确认该用户不存在，无需回源。 */
        record Absent() implements Lookup { }

        record Miss() implements Lookup { }
    }

    /** 批量读取：返回 Map 只含命中的条目（Hit/Absent），缺席的 id 即 Miss，需回源。 */
    public Map<Long, Lookup> loadAll(List<Long> userIds) {
        if (!properties.enabled() || userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        try {
            List<String> keys = userIds.stream().map(id -> KEY_PREFIX + id).toList();
            List<String> values = redisTemplate.opsForValue().multiGet(keys);
            Map<Long, Lookup> result = new HashMap<>();
            if (values == null) {
                return Map.of();
            }
            for (int i = 0; i < userIds.size() && i < values.size(); i++) {
                String json = values.get(i);
                if (!StringUtils.hasText(json)) continue;
                Long id = userIds.get(i);
                if (MISSING_TOMBSTONE.equals(json)) {
                    result.put(id, new Lookup.Absent());
                } else {
                    result.put(id, new Lookup.Hit(objectMapper.readValue(json, UserSummaryVO.class)));
                }
            }
            return result;
        } catch (RuntimeException | JsonProcessingException failure) {
            log.debug("用户摘要缓存读取失败，回源数据库: size={}, type={}",
                    userIds.size(), failure.getClass().getSimpleName());
            return Map.of();
        }
    }

    /** 批量写入摘要（pipeline 一次往返，逐 key 独立抖动 TTL）。 */
    public void store(Map<Long, UserSummaryVO> users) {
        if (!properties.enabled() || users == null || users.isEmpty()) return;
        try {
            List<PendingWrite> writes = new ArrayList<>(users.size());
            for (Map.Entry<Long, UserSummaryVO> entry : users.entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null) continue;
                writes.add(new PendingWrite(
                        (KEY_PREFIX + entry.getKey()).getBytes(StandardCharsets.UTF_8),
                        objectMapper.writeValueAsBytes(entry.getValue()),
                        withJitter(properties.ttl())));
            }
            pipelineSet(writes);
        } catch (RuntimeException | JsonProcessingException failure) {
            log.debug("用户摘要缓存写入失败，跳过: size={}, type={}",
                    users.size(), failure.getClass().getSimpleName());
        }
    }

    public void storeMissing(List<Long> userIds) {
        if (!properties.enabled() || userIds == null || userIds.isEmpty()) return;
        try {
            List<PendingWrite> writes = new ArrayList<>(userIds.size());
            for (Long userId : userIds) {
                if (userId == null) continue;
                writes.add(new PendingWrite(
                        (KEY_PREFIX + userId).getBytes(StandardCharsets.UTF_8),
                        MISSING_TOMBSTONE.getBytes(StandardCharsets.UTF_8),
                        withJitter(properties.missingTtl())));
            }
            pipelineSet(writes);
        } catch (RuntimeException failure) {
            log.debug("用户空值墓碑写入失败，跳过: size={}", userIds.size());
        }
    }

    /** 改资料（昵称/头像）提交后失效；无事务时立即执行。 */
    public void evict(Long userId) {
        if (!properties.enabled() || userId == null) return;
        evictAfterCommit(() -> deleteQuietly(KEY_PREFIX + userId));
    }

    private void pipelineSet(List<PendingWrite> writes) {
        if (writes.isEmpty()) return;
        redisTemplate.executePipelined((RedisCallback<Object>) connection -> {
            RedisStringCommands commands = connection.stringCommands();
            for (PendingWrite write : writes) {
                commands.set(write.key(), write.value(),
                        Expiration.from(write.ttl()), RedisStringCommands.SetOption.UPSERT);
            }
            return null;
        });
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

    private record PendingWrite(byte[] key, byte[] value, Duration ttl) {
    }
}
