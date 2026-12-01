package com.foodorder.aichat.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.aichat.config.AiProperties;
import com.foodorder.common.exception.BusinessException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.util.List;
import java.util.Set;

/** 查询指代与本人选择分别保存；状态不能替代实时工具事实、归属校验或确认。 */
public class PythonTaskStateStore {
    private static final DefaultRedisScript<String> LOAD = new DefaultRedisScript<>("""
            return cjson.encode({revision=tonumber(redis.call('HGET', KEYS[1], 'revision') or '0'),
                query=redis.call('HGET', KEYS[1], 'query') or '',
                selection=redis.call('HGET', KEYS[1], 'selection') or ''})
            """, String.class);
    private static final DefaultRedisScript<String> QUERY = new DefaultRedisScript<>("""
            if tonumber(redis.call('HGET', KEYS[1], 'revision') or '0') ~= tonumber(ARGV[1]) then return 'CONFLICT' end
            redis.call('HSET', KEYS[1], 'query', ARGV[2])
            redis.call('HINCRBY', KEYS[1], 'revision', 1)
            redis.call('EXPIRE', KEYS[1], ARGV[3])
            return 'OK'
            """, String.class);
    private static final DefaultRedisScript<String> SELECT = new DefaultRedisScript<>("""
            redis.call('HSET', KEYS[1], 'selection', ARGV[1])
            redis.call('EXPIRE', KEYS[1], ARGV[2])
            return 'OK'
            """, String.class);
    private final RedisTemplate<String, Object> redis;
    private final ObjectMapper json;
    private final long ttl;

    public record Query(String topic, String subjectId) {
        public Query {
            if (!Set.of("none", "orders", "dishes", "merchants").contains(topic)
                    || (subjectId != null && (!subjectId.matches("[1-9][0-9]{0,18}")
                    || new java.math.BigInteger(subjectId).bitLength() > 63))
                    || ("none".equals(topic) && subjectId != null)) {
                throw new IllegalArgumentException("Invalid task reference");
            }
        }
        public static Query empty() { return new Query("none", null); }
    }
    // 不存令牌、预览或模型正文；确认进度每次仍查询原动作状态，不能相信缓存中的快照。
    public record Selection(String selectionId, String stage, JsonNode arguments, String actionId,
                            List<String> requiredSteps) { }
    public record State(long revision, Query query, Selection selection) { }

    public PythonTaskStateStore(RedisTemplate<String, Object> redis, ObjectMapper json, AiProperties properties) {
        this.redis = redis;
        this.json = json;
        this.ttl = properties.getChat().getSessionTtlSeconds();
    }

    public static String key(Long userId, String role, String conversationId) {
        String history = PythonChatSessionService.key(userId, role, conversationId);
        return "chat:task:python:v1:{" + userId + ":" + role + "}:"
                + history.substring(history.lastIndexOf(':') + 1);
    }

    public State load(Long userId, String role, String conversationId) {
        try {
            String data = redis.execute(LOAD, new StringRedisSerializer(), new StringRedisSerializer(),
                    List.of(key(userId, role, conversationId)));
            if (data == null || data.length() > 8192) { throw unavailable(); }
            JsonNode node = json.readTree(data);
            Query query = node.path("query").asText().isEmpty() ? Query.empty()
                    : json.readValue(node.get("query").asText(), Query.class);
            Selection selection = node.path("selection").asText().isEmpty() ? null
                    : json.readValue(node.get("selection").asText(), Selection.class);
            return new State(node.path("revision").longValue(), query, selection);
        } catch (Exception ex) { throw unavailable(); }
    }

    public void query(Long userId, String role, String conversationId, long revision, Query query) {
        try {
            String result = redis.execute(QUERY, new StringRedisSerializer(), new StringRedisSerializer(),
                    List.of(key(userId, role, conversationId)), Long.toString(revision),
                    json.writeValueAsString(query), Long.toString(ttl));
            if ("CONFLICT".equals(result)) {
                throw new BusinessException(409, "会话查询状态已变化，请明确对象后重新查询");
            }
            if (!"OK".equals(result)) { throw unavailable(); }
        } catch (BusinessException ex) { throw ex; }
        catch (Exception ex) { throw unavailable(); }
    }

    public void selected(Long userId, String role, String conversationId, Selection selection) {
        try {
            String data = json.writeValueAsString(selection);
            if (data.length() > 6144 || data.contains("confirmationToken")) { throw unavailable(); }
            String result = redis.execute(SELECT, new StringRedisSerializer(), new StringRedisSerializer(),
                    List.of(key(userId, role, conversationId)), data, Long.toString(ttl));
            if (!"OK".equals(result)) { throw unavailable(); }
        } catch (Exception ex) { throw unavailable(); }
    }

    public void clear(Long userId, String role, String conversationId) {
        try { redis.delete(key(userId, role, conversationId)); }
        catch (RuntimeException ex) { throw unavailable(); }
    }

    private BusinessException unavailable() {
        return new BusinessException(503, "实验任务状态暂不可用，请保留原选择，稍后查询");
    }
}
