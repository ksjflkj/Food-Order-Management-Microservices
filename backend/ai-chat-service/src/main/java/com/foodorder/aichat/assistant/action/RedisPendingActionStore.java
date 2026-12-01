package com.foodorder.aichat.assistant.action;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.exception.BusinessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class RedisPendingActionStore implements PendingActionStore {
    private static final String KEY_PREFIX = "chat:assistant:action:";
    private static final TypeReference<Map<String, Object>> SUMMARY_TYPE = new TypeReference<>() {
    };
    private static final RedisScript<String> SAVE_SCRIPT = RedisScript.of("""
            redis.call('HSET', KEYS[1],
                'action_id', ARGV[1],
                'user_id', ARGV[2],
                'role', ARGV[3],
                'type', ARGV[4],
                'status', ARGV[5],
                'confirmation_token_hash', ARGV[6],
                'summary', ARGV[7],
                'created_at', ARGV[8],
                'expires_at', ARGV[9])
            if redis.call('EXPIRE', KEYS[1], ARGV[10]) ~= 1 then
                redis.call('DEL', KEYS[1])
                return 'TTL_FAILED'
            end
            return 'SAVED'
            """, String.class);
    private static final RedisScript<String> CANCEL_SCRIPT = RedisScript.of("""
            if redis.call('EXISTS', KEYS[1]) == 0 then
                return 'NOT_FOUND'
            end
            if redis.call('HGET', KEYS[1], 'user_id') ~= ARGV[1]
                    or redis.call('HGET', KEYS[1], 'role') ~= ARGV[2] then
                return 'FORBIDDEN'
            end
            local status = redis.call('HGET', KEYS[1], 'status')
            if status == 'CANCELLED' then
                return 'CANCELLED'
            end
            if status ~= 'PENDING_CONFIRMATION' then
                return 'CONFLICT'
            end
            redis.call('HSET', KEYS[1], 'status', 'CANCELLED', 'updated_at', ARGV[3])
            return 'CANCELLED'
            """, String.class);
    private static final RedisScript<String> CLAIM_SCRIPT = RedisScript.of("""
            if redis.call('EXISTS', KEYS[1]) == 0 then
                return 'NOT_FOUND'
            end
            if redis.call('HGET', KEYS[1], 'user_id') ~= ARGV[1]
                    or redis.call('HGET', KEYS[1], 'role') ~= ARGV[2] then
                return 'FORBIDDEN'
            end
            if redis.call('HGET', KEYS[1], 'confirmation_token_hash') ~= ARGV[3] then
                return 'INVALID_TOKEN'
            end
            local status = redis.call('HGET', KEYS[1], 'status')
            if status == 'SUCCEEDED' then
                return 'SUCCEEDED'
            end
            if status ~= 'PENDING_CONFIRMATION' and status ~= 'RETRYABLE' then
                return 'CONFLICT'
            end
            redis.call('HSET', KEYS[1], 'status', 'EXECUTING', 'updated_at', ARGV[4])
            return 'CLAIMED'
            """, String.class);
    private static final RedisScript<String> COMPLETE_SCRIPT = RedisScript.of("""
            if redis.call('EXISTS', KEYS[1]) == 0 then
                return 'NOT_FOUND'
            end
            if redis.call('HGET', KEYS[1], 'user_id') ~= ARGV[1]
                    or redis.call('HGET', KEYS[1], 'role') ~= ARGV[2] then
                return 'FORBIDDEN'
            end
            local status = redis.call('HGET', KEYS[1], 'status')
            if status == ARGV[3] then
                return 'UPDATED'
            end
            if status ~= 'EXECUTING' then
                return 'CONFLICT'
            end
            redis.call(
                'HSET', KEYS[1],
                'status', ARGV[3],
                'summary', ARGV[4],
                'updated_at', ARGV[5]
            )
            return 'UPDATED'
            """, String.class);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public RedisPendingActionStore(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    @Override
    public void save(PendingAction action, long ttlSeconds) {
        if (ttlSeconds <= 0) {
            throw unavailable(new IllegalArgumentException("Pending action TTL must be positive"));
        }
        try {
            String key = key(action.actionId());
            String result = redisTemplate.execute(
                    SAVE_SCRIPT,
                    List.of(key),
                    action.actionId(),
                    action.userId().toString(),
                    action.role(),
                    action.type().name(),
                    action.status().name(),
                    action.confirmationTokenHash(),
                    objectMapper.writeValueAsString(action.summary()),
                    action.createdAt().toString(),
                    action.expiresAt().toString(),
                    Long.toString(ttlSeconds)
            );
            if (!"SAVED".equals(result)) {
                throw new IllegalStateException("Pending action TTL could not be applied");
            }
        } catch (JsonProcessingException | RuntimeException ex) {
            throw unavailable(ex);
        }
    }

    @Override
    public Optional<PendingAction> find(String actionId) {
        try {
            Map<Object, Object> fields = redisTemplate.opsForHash().entries(key(actionId));
            if (fields == null || fields.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(new PendingAction(
                    field(fields, "action_id"),
                    Long.valueOf(field(fields, "user_id")),
                    field(fields, "role"),
                    AssistantActionType.valueOf(field(fields, "type")),
                    AssistantActionStatus.valueOf(field(fields, "status")),
                    field(fields, "confirmation_token_hash"),
                    objectMapper.readValue(field(fields, "summary"), SUMMARY_TYPE),
                    Instant.parse(field(fields, "created_at")),
                    Instant.parse(field(fields, "expires_at"))
            ));
        } catch (JsonProcessingException | RuntimeException ex) {
            throw unavailable(ex);
        }
    }

    @Override
    public PendingActionTransition claim(
            String actionId,
            Long userId,
            String role,
            String confirmationTokenHash
    ) {
        return executeTransition(
                CLAIM_SCRIPT,
                actionId,
                userId.toString(), role, confirmationTokenHash, Instant.now().toString()
        );
    }

    @Override
    public PendingActionTransition complete(
            String actionId,
            Long userId,
            String role,
            AssistantActionStatus targetStatus,
            Map<String, Object> summary
    ) {
        try {
            return executeTransition(
                    COMPLETE_SCRIPT,
                    actionId,
                    userId.toString(),
                    role,
                    targetStatus.name(),
                    objectMapper.writeValueAsString(summary == null ? Map.of() : summary),
                    Instant.now().toString()
            );
        } catch (JsonProcessingException ex) {
            throw unavailable(ex);
        }
    }

    @Override
    public PendingActionTransition cancel(String actionId, Long userId, String role) {
        return executeTransition(
                CANCEL_SCRIPT,
                actionId,
                userId.toString(), role, Instant.now().toString()
        );
    }

    private PendingActionTransition executeTransition(
            RedisScript<String> script,
            String actionId,
            String... arguments
    ) {
        try {
            String result = redisTemplate.execute(
                    script,
                    List.of(key(actionId)),
                    (Object[]) arguments
            );
            if (result == null) {
                throw new IllegalStateException("Redis returned no pending action transition");
            }
            return PendingActionTransition.valueOf(result);
        } catch (RuntimeException ex) {
            if (ex instanceof BusinessException businessException) {
                throw businessException;
            }
            throw unavailable(ex);
        }
    }

    private String field(Map<Object, Object> fields, String name) {
        Object value = fields.get(name);
        if (value == null) {
            throw new IllegalStateException("Missing pending action field: " + name);
        }
        return value.toString();
    }

    private String key(String actionId) {
        return KEY_PREFIX + actionId;
    }

    private BusinessException unavailable(Exception cause) {
        return new BusinessException(503, "助手动作状态暂时不可用");
    }
}
