package com.foodorder.aichat.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.aichat.config.AiProperties;
import com.foodorder.aichat.vo.ChatMessageVO;
import com.foodorder.aichat.resilience.PythonEngineMetrics;
import com.foodorder.common.exception.BusinessException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/** 实验历史采用独立 key；Redis 故障不能悄悄丢失上下文或回落旧历史。 */
public class PythonChatSessionService {
    private static final DefaultRedisScript<String> APPEND = new DefaultRedisScript<>("""
            redis.call('RPUSH', KEYS[1], ARGV[1])
            redis.call('LTRIM', KEYS[1], -tonumber(ARGV[2]), -1)
            redis.call('EXPIRE', KEYS[1], ARGV[3])
            return 'OK'
            """, String.class);
    private final RedisTemplate<String, Object> redis;
    private final ObjectMapper mapper;
    private final AiProperties properties;
    private final PythonEngineMetrics metrics;

    public PythonChatSessionService(RedisTemplate<String, Object> redis, ObjectMapper mapper,
                                    AiProperties properties) {
        this(redis, mapper, properties, PythonEngineMetrics.noop());
    }

    public PythonChatSessionService(RedisTemplate<String, Object> redis, ObjectMapper mapper,
                                    AiProperties properties, PythonEngineMetrics metrics) {
        this.redis = redis;
        this.mapper = mapper;
        this.properties = properties;
        this.metrics = metrics;
    }

    public static void requireConversationId(String conversationId) {
        if (conversationId == null || !conversationId.matches("[A-Za-z0-9_-]{1,64}")) {
            throw new BusinessException(400, "实验会话编号不合法，请开始新的会话");
        }
    }

    public static String key(Long userId, String role, String conversationId) {
        requireConversationId(conversationId);
        if (userId == null || userId <= 0 || !"USER".equals(role)) {
            throw new BusinessException(403, "当前身份无权访问实验会话");
        }
        try {
            String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(conversationId.getBytes(StandardCharsets.UTF_8)));
            return "chat:session:python:v1:" + userId + ":" + role + ":" + hash;
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable");
        }
    }

    public List<ChatMessageVO> history(Long userId, String role, String conversationId) {
        String key = key(userId, role, conversationId);
        try {
            // Lua 追加的是 UTF-8 JSON；读取也显式使用同一序列化方式，不能套用旧 Java 会话的 JDK serializer。
            List<byte[]> stored = redis.execute((RedisCallback<List<byte[]>>) connection ->
                    connection.listCommands().lRange(key.getBytes(StandardCharsets.UTF_8), -20, -1));
            var result = new ArrayList<ChatMessageVO>();
            if (stored != null) {
                for (byte[] entry : stored) { result.add(mapper.readValue(entry, ChatMessageVO.class)); }
            }
            return List.copyOf(result);
        } catch (Exception ex) { throw unavailable(); }
    }

    public void append(Long userId, String role, String conversationId, String messageRole, String content) {
        String key = key(userId, role, conversationId);
        try {
            String result = redis.execute(APPEND, new StringRedisSerializer(), new StringRedisSerializer(),
                    List.of(key), mapper.writeValueAsString(new ChatMessageVO(messageRole, content, LocalDateTime.now())),
                    Integer.toString(Math.min(20, properties.getChat().getMaxHistoryRounds() * 2)),
                    Long.toString(properties.getChat().getSessionTtlSeconds()));
            if (!"OK".equals(result)) { throw new IllegalStateException("Session append failed"); }
        } catch (Exception ex) { throw unavailable(); }
    }

    public void clear(Long userId, String role, String conversationId) {
        String key = key(userId, role, conversationId);
        try { redis.delete(key); }
        catch (RuntimeException ex) { throw unavailable(); }
    }

    private BusinessException unavailable() {
        metrics.sessionFailure();
        return new BusinessException(503, "实验会话服务暂不可用，请稍后重试");
    }
}
