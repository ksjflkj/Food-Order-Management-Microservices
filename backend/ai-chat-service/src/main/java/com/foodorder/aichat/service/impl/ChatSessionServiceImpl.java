package com.foodorder.aichat.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.aichat.config.AiProperties;
import com.foodorder.aichat.service.ChatSessionService;
import com.foodorder.aichat.vo.ChatMessageVO;
import com.foodorder.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

@Service
@Slf4j
public class ChatSessionServiceImpl implements ChatSessionService {
    private static final String SESSION_KEY_PREFIX = "chat:session:v2:";
    private static final String LEGACY_SESSION_KEY_PREFIX = "chat:session:";
    private static final String DAILY_COUNT_KEY_PREFIX = "chat:daily:v2:";
    private static final long DAILY_COUNT_TTL_MILLIS = TimeUnit.HOURS.toMillis(24);
    private static final RedisScript<String> DAILY_COUNT_SCRIPT = new DefaultRedisScript<>(
            "local current = tonumber(redis.call('GET', KEYS[1]) or '0')\n"
                    + "local limit = tonumber(ARGV[2])\n"
                    + "local count = current\n"
                    + "if current <= limit then\n"
                    + "  count = current + 1\n"
                    + "  redis.call('SET', KEYS[1], count, 'KEEPTTL')\n"
                    + "elseif current > limit + 1 then\n"
                    + "  count = limit + 1\n"
                    + "  redis.call('SET', KEYS[1], count, 'KEEPTTL')\n"
                    + "end\n"
                    + "local ttl = redis.call('PTTL', KEYS[1])\n"
                    + "if ttl < 0 then\n"
                    + "  redis.call('PEXPIRE', KEYS[1], ARGV[1])\n"
                    + "  ttl = redis.call('PTTL', KEYS[1])\n"
                    + "end\n"
                    + "return tostring(count) .. '|' .. tostring(ttl)",
            String.class
    );
    private static final RedisSerializer<String> SCRIPT_ARGUMENT_SERIALIZER = new StringRedisSerializer();
    private static final RedisSerializer<String> SCRIPT_RESULT_SERIALIZER = new StringRedisSerializer();

    private final RedisTemplate<String, Object> redisTemplate;
    private final AiProperties aiProperties;
    private final ObjectMapper objectMapper;

    public ChatSessionServiceImpl(RedisTemplate<String, Object> redisTemplate, AiProperties aiProperties, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.aiProperties = aiProperties;
        this.objectMapper = objectMapper;
    }

    @Override
    public void appendMessage(Long userId, String userRole, String messageRole, String content) {
        String key = sessionKey(userId, userRole);
        ChatMessageVO message = new ChatMessageVO(messageRole, content, LocalDateTime.now());
        try {
            redisTemplate.opsForList().rightPush(key, objectMapper.writeValueAsString(message));
            int maxSize = aiProperties.getChat().getMaxHistoryRounds() * 2;
            Long size = redisTemplate.opsForList().size(key);
            if (size != null && size > maxSize) {
                redisTemplate.opsForList().leftPop(key);
            }
            redisTemplate.expire(key, aiProperties.getChat().getSessionTtlSeconds(), TimeUnit.SECONDS);
        } catch (Exception e) {
            log.error("保存聊天消息到 Redis 失败, userId={}, role={}", userId, userRole, e);
        }
    }

    @Override
    public List<ChatMessageVO> getHistory(Long userId, String username, String userRole) {
        String key = sessionKey(userId, userRole);
        try {
            return readHistory(migrateLegacySessionIfNeeded(key, username));
        } catch (Exception e) {
            log.error("读取聊天历史失败, userId={}, role={}", userId, userRole, e);
            return new ArrayList<>();
        }
    }

    @Override
    public void clearSession(Long userId, String username, String userRole) {
        String currentKey = sessionKey(userId, userRole);
        if (username == null || username.isBlank()) {
            redisTemplate.delete(currentKey);
            return;
        }
        redisTemplate.delete(List.of(currentKey, legacySessionKey(username)));
    }

    @Override
    public boolean checkAndIncrementDailyCount(Long userId, String userRole, int dailyLimit) {
        String key = dailyCountKey(userId, userRole);
        String rawResult;
        try {
            rawResult = redisTemplate.execute(
                    DAILY_COUNT_SCRIPT,
                    SCRIPT_ARGUMENT_SERIALIZER,
                    SCRIPT_RESULT_SERIALIZER,
                    List.of(key),
                    Long.toString(DAILY_COUNT_TTL_MILLIS),
                    Integer.toString(dailyLimit)
            );
        } catch (Exception e) {
            log.error("检查每日消息限制失败, userId={}, role={}", userId, userRole, e);
            throw quotaUnavailable();
        }
        CounterSnapshot snapshot = parseSnapshot(rawResult, userId, userRole);
        if (snapshot.count() > dailyLimit) {
            throw new BusinessException(
                    429,
                    "您今日的咨询次数已达上限（" + dailyLimit + "次），请明天再来～",
                    snapshot.retryAfter()
            );
        }
        return true;
    }

    private CounterSnapshot parseSnapshot(String rawResult, Long userId, String userRole) {
        if (rawResult == null || rawResult.isBlank()) {
            log.error("检查每日消息限制返回空结果, userId={}, role={}", userId, userRole);
            throw quotaUnavailable();
        }
        String[] parts = rawResult.split("\\|", -1);
        if (parts.length != 2) {
            log.error("检查每日消息限制返回格式非法, userId={}, role={}, result={}", userId, userRole, rawResult);
            throw quotaUnavailable();
        }
        try {
            long count = Long.parseLong(parts[0]);
            long ttlMillis = Long.parseLong(parts[1]);
            return new CounterSnapshot(count, retryAfter(ttlMillis));
        } catch (NumberFormatException e) {
            log.error("检查每日消息限制返回数值非法, userId={}, role={}, result={}", userId, userRole, rawResult, e);
            throw quotaUnavailable();
        }
    }

    private String retryAfter(long ttlMillis) {
        long retryAfterSeconds = ttlMillis <= 0 ? 1L : Math.max(1L, (ttlMillis + 999L) / 1000L);
        return Long.toString(retryAfterSeconds);
    }

    private BusinessException quotaUnavailable() {
        return new BusinessException(503, "智能助手配额服务暂时不可用，请稍后重试");
    }

    private record CounterSnapshot(long count, String retryAfter) {
    }

    private List<ChatMessageVO> readHistory(String key) throws Exception {
        Long size = redisTemplate.opsForList().size(key);
        if (size == null || size == 0) {
            return new ArrayList<>();
        }
        List<Object> rawList = redisTemplate.opsForList().range(key, 0, -1);
        List<ChatMessageVO> result = new ArrayList<>();
        if (rawList != null) {
            for (Object raw : rawList) {
                result.add(objectMapper.readValue(raw.toString(), ChatMessageVO.class));
            }
        }
        return result;
    }

    private String migrateLegacySessionIfNeeded(String currentKey, String username) {
        if (username == null || username.isBlank() || Boolean.TRUE.equals(redisTemplate.hasKey(currentKey))) {
            return currentKey;
        }
        String legacyKey = legacySessionKey(username);
        if (!Boolean.TRUE.equals(redisTemplate.hasKey(legacyKey))) {
            return currentKey;
        }
        if (Boolean.TRUE.equals(redisTemplate.renameIfAbsent(legacyKey, currentKey))
                || Boolean.TRUE.equals(redisTemplate.hasKey(currentKey))) {
            return currentKey;
        }
        return legacyKey;
    }

    private String sessionKey(Long userId, String userRole) {
        return SESSION_KEY_PREFIX + userId + ":" + normalizeRole(userRole);
    }

    private String legacySessionKey(String username) {
        return LEGACY_SESSION_KEY_PREFIX + username;
    }

    private String dailyCountKey(Long userId, String userRole) {
        String today = LocalDate.now().toString().replace("-", "");
        return DAILY_COUNT_KEY_PREFIX + userId + ":" + normalizeRole(userRole) + ":" + today;
    }

    private String normalizeRole(String role) {
        return role == null || role.isBlank() ? "USER" : role.toUpperCase(Locale.ROOT);
    }
}
