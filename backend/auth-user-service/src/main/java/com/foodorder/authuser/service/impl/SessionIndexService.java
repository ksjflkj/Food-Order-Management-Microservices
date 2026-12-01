package com.foodorder.authuser.service.impl;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.exception.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

@Service
public class SessionIndexService {
    static final int BATCH_SIZE = 100;
    static final String INDEX_KEY_PREFIX = "auth:session-index:";
    static final String MIGRATION_STATE_KEY = "auth:session-index-migration:v1";
    private static final String SESSION_KEY_PREFIX = "auth:sessions:";
    private static final int MIGRATION_SCAN_COUNT = 200;

    // 使用 Redis 时钟和 session 的实际 TTL，索引不能比仍存活的任一会话更早过期。
    static final String INDEX_LUA = """
            local function expireIndex(indexKey)
                local latest = redis.call('ZREVRANGE', indexKey, 0, 0, 'WITHSCORES')
                if #latest == 0 then return end
                if latest[2] == 'inf' then
                    redis.call('PERSIST', indexKey)
                else
                    redis.call('PEXPIREAT', indexKey, math.floor(tonumber(latest[2])))
                end
            end
            local function indexSession(indexKey, sessionId, ttl)
                local expiresAt = '+inf'
                if ttl >= 0 then
                    local now = redis.call('TIME')
                    expiresAt = tonumber(now[1]) * 1000 + math.floor(tonumber(now[2]) / 1000) + ttl
                end
                redis.call('ZADD', indexKey, expiresAt, sessionId)
                expireIndex(indexKey)
            end
            """;

    // 全库 SCAN 只用于一次性后台迁移，每次调度只推进一个游标批次。
    // 游标和索引在同一脚本中推进，多实例无需额外分布式锁，失败可重复执行。
    private static final DefaultRedisScript<Long> MIGRATE_SCRIPT = new DefaultRedisScript<>(INDEX_LUA + """
            local cursor = redis.call('GET', KEYS[1]) or '0'
            if cursor == 'DONE' then return 1 end
            local page = redis.call('SCAN', cursor, 'MATCH', 'auth:sessions:*', 'COUNT', ARGV[1])
            for _, sessionKey in ipairs(page[2]) do
                local userId, sessionId = string.match(sessionKey, '^auth:sessions:([^:]+):([^:]+)$')
                if userId and sessionId and string.len(sessionId) <= 128 then
                    local ttl = redis.call('PTTL', sessionKey)
                    if ttl > 0 or ttl == -1 then
                        indexSession(ARGV[2] .. userId, sessionId, ttl)
                    end
                end
            end
            if page[1] == '0' then
                redis.call('SET', KEYS[1], 'DONE')
                return 1
            end
            redis.call('SET', KEYS[1], page[1])
            return 0
            """, Long.class);

    private static final DefaultRedisScript<Long> REVOKE_SCRIPT = new DefaultRedisScript<>(INDEX_LUA + """
            local raw = redis.call('GET', KEYS[1])
            local pointer = redis.call('GET', KEYS[2])
            local remaining = redis.call('PTTL', KEYS[1])
            local data = nil
            if raw then
                local ok, decoded = pcall(cjson.decode, raw)
                if ok and type(decoded) == 'table' then data = decoded end
            end
            if data then
                local reference = data.refreshTokenHash or data.refreshTokenId
                if type(reference) == 'string' and string.len(reference) > 0 then
                    redis.call('DEL', ARGV[4] .. reference)
                end
                if type(data.familyId) == 'string' and string.len(data.familyId) > 0 then
                    redis.call('SET', ARGV[5] .. data.familyId, 'revoked', 'PX',
                        math.max(tonumber(ARGV[3]), remaining))
                end
            end
            if pointer and string.len(pointer) > 0 then
                redis.call('DEL', ARGV[4] .. pointer)
            end
            redis.call('SET', KEYS[3], '1', 'PX', math.max(tonumber(ARGV[2]), tonumber(ARGV[3]), remaining))
            redis.call('DEL', KEYS[1], KEYS[2])
            redis.call('ZREM', KEYS[4], ARGV[1])
            expireIndex(KEYS[4])
            return 1
            """, Long.class);

    private static final DefaultRedisScript<Long> PRUNE_SCRIPT = new DefaultRedisScript<>(INDEX_LUA + """
            for i = 2, #ARGV do
                if redis.call('EXISTS', ARGV[1] .. ARGV[i]) == 0 then
                    redis.call('ZREM', KEYS[1], ARGV[i])
                end
            end
            expireIndex(KEYS[1])
            return 1
            """, Long.class);

    private final StringRedisTemplate redisTemplate;
    private final long accessTokenExpiration;
    private final long refreshTokenExpiration;

    public SessionIndexService(
            StringRedisTemplate redisTemplate,
            @Value("${jwt.expiration:86400000}") long accessTokenExpiration,
            @Value("${foodorder.auth.refresh-token-expiration:604800000}") long refreshTokenExpiration
    ) {
        this.redisTemplate = redisTemplate;
        this.accessTokenExpiration = accessTokenExpiration > 0 ? accessTokenExpiration : 86_400_000L;
        this.refreshTokenExpiration = refreshTokenExpiration > 0 ? refreshTokenExpiration : 604_800_000L;
    }

    public boolean migrateNextBatch() {
        Long result = redisTemplate.execute(MIGRATE_SCRIPT, List.of(MIGRATION_STATE_KEY),
                Integer.toString(MIGRATION_SCAN_COUNT), INDEX_KEY_PREFIX);
        if (result == null) {
            throw unavailable();
        }
        return result == 1L;
    }

    void forEachBatch(Long userId, Consumer<List<String>> consumer) {
        requireUserId(userId);
        try {
            if (!"DONE".equals(redisTemplate.opsForValue().get(MIGRATION_STATE_KEY))) {
                throw new BusinessException(503, "会话索引正在初始化，请稍后重试");
            }
            // ZSCAN 只遍历本用户的索引，不随 Redis 数据库总键数增长；每批业务处理最多 100 个。
            try (var cursor = redisTemplate.opsForZSet().scan(indexKey(userId),
                    ScanOptions.scanOptions().count(BATCH_SIZE).build())) {
                List<String> batch = new ArrayList<>(BATCH_SIZE);
                while (cursor.hasNext()) {
                    String sessionId = cursor.next().getValue();
                    if (!validSessionId(sessionId)) {
                        continue;
                    }
                    batch.add(sessionId);
                    if (batch.size() == BATCH_SIZE) {
                        consumer.accept(List.copyOf(batch));
                        batch.clear();
                    }
                }
                if (!batch.isEmpty()) {
                    consumer.accept(List.copyOf(batch));
                }
            }
        } catch (DataAccessException exception) {
            throw unavailable();
        }
    }

    void pruneMissing(Long userId, List<String> sessionIds) {
        if (sessionIds.isEmpty()) {
            return;
        }
        List<String> arguments = new ArrayList<>(sessionIds.size() + 1);
        arguments.add(SESSION_KEY_PREFIX + userId + ":");
        arguments.addAll(sessionIds);
        // 再次确认会话仍不存在，不能根据 MGET 的旧结果删掉刚被刷新续期的索引成员。
        redisTemplate.execute(PRUNE_SCRIPT, List.of(indexKey(userId)), arguments.toArray());
    }

    public void revokeSession(Long userId, String sessionId) {
        requireUserId(userId);
        if (!validSessionId(sessionId)) {
            throw new BusinessException("会话标识无效");
        }
        try {
            Long result = redisTemplate.execute(REVOKE_SCRIPT, List.of(
                            sessionKey(userId, sessionId),
                            "auth:session-token:" + userId + ":" + sessionId,
                            SecurityConstants.SESSION_REVOCATION_KEY_PREFIX + userId + ":" + sessionId,
                            indexKey(userId)),
                    sessionId, Long.toString(accessTokenExpiration), Long.toString(refreshTokenExpiration),
                    "auth:refresh:", "auth:refresh:family:");
            if (result == null || result != 1L) {
                throw unavailable();
            }
        } catch (DataAccessException exception) {
            throw unavailable();
        }
    }

    public void revokeAllSessions(Long userId) {
        forEachBatch(userId, batch -> batch.forEach(sessionId -> revokeSession(userId, sessionId)));
    }

    static String indexKey(Long userId) {
        return INDEX_KEY_PREFIX + userId;
    }

    static String sessionKey(Long userId, String sessionId) {
        return SESSION_KEY_PREFIX + userId + ":" + sessionId;
    }

    static boolean validSessionId(String sessionId) {
        return sessionId != null && !sessionId.isBlank() && sessionId.length() <= 128 && sessionId.indexOf(':') < 0;
    }

    private void requireUserId(Long userId) {
        if (userId == null) {
            throw new BusinessException("缺少用户身份");
        }
    }

    private BusinessException unavailable() {
        return new BusinessException(503, "认证状态暂不可用，请稍后再试");
    }
}
