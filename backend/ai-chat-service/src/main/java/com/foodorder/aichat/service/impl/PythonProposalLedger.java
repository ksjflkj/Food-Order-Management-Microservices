package com.foodorder.aichat.service.impl;

import com.foodorder.common.exception.BusinessException;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;

/** 意图与消息双重占位；只记录选择与动作号，不缓存确认令牌或模型响应。 */
public class PythonProposalLedger {
    private static final DefaultRedisScript<String> CLAIM = new DefaultRedisScript<>("""
            local prior = redis.call('GET', KEYS[2])
            if prior and prior ~= ARGV[1] then return 'CONFLICT' end
            if redis.call('EXISTS', KEYS[1]) == 1 then
                if redis.call('HGET', KEYS[1], 'fingerprint') ~= ARGV[2] then return 'CONFLICT' end
                redis.call('SET', KEYS[2], ARGV[1], 'EX', 86400)
                return redis.call('HGET', KEYS[1], 'state')
            end
            local active = redis.call('GET', KEYS[3])
            if active and active ~= ARGV[3] then return 'ACTIVE:' .. active end
            redis.call('HSET', KEYS[1], 'fingerprint', ARGV[2], 'state', 'STARTED',
                'actionId', ARGV[3], 'selection', ARGV[4])
            redis.call('EXPIRE', KEYS[1], 86400)
            redis.call('SET', KEYS[2], ARGV[1], 'EX', 86400)
            redis.call('SET', KEYS[3], ARGV[3], 'EX', 86400)
            return 'NEW'
            """, String.class);
    private static final DefaultRedisScript<String> FINISH = new DefaultRedisScript<>("""
            if redis.call('HGET', KEYS[1], 'fingerprint') ~= ARGV[1] then return 'CONFLICT' end
            if redis.call('HGET', KEYS[1], 'state') == 'NO_PROPOSAL' then return 'OK' end
            redis.call('HSET', KEYS[1], 'state', ARGV[2])
            if ARGV[2] == 'NO_PROPOSAL' and redis.call('GET', KEYS[2]) == ARGV[3] then redis.call('DEL', KEYS[2]) end
            return 'OK'
            """, String.class);
    private static final DefaultRedisScript<String> RELEASE = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) == ARGV[1] then redis.call('DEL', KEYS[1]) end
            return 'OK'
            """,String.class);
    private final RedisTemplate<String, Object> redis;

    public PythonProposalLedger(RedisTemplate<String, Object> redis) { this.redis = redis; }

    public record Intent(String key, String messageKey, String conversationKey, String selectionHash, String fingerprint, String actionId, String selection) { }

    public static Intent intent(Long userId, String conversationId, String clientMessageId,
                                String selectionId, String stage, String selection) {
        PythonChatSessionService.requireConversationId(conversationId);
        if (userId == null || userId <= 0 || selectionId == null || !selectionId.matches("[A-Za-z0-9_-]{16,64}")
                || clientMessageId == null || !clientMessageId.matches("[A-Za-z0-9_-]{1,64}")) {
            throw new BusinessException(400, "提案意图或消息编号不合法");
        }
        String selectionHash = hash(selectionId);
        String prefix = "chat:proposal:python:v1:{" + userId + ":USER}:";
        String fingerprint = hash(conversationId + "\n" + stage + "\n" + selection);
        // 下单会把原动作号作为 source_no 写入 VARCHAR(50)；160 位摘要连同前缀共 47 字符。
        String actionId = "act-py-" + hash(userId + "\nUSER\n" + selectionId).substring(0, 40);
        return new Intent(prefix + "selection:" + selectionHash, prefix + "message:" + hash(conversationId + "\n" + clientMessageId),
                prefix + "active:" + hash(conversationId),
                selectionHash, fingerprint, actionId, selection);
    }

    public String claim(Intent intent) {
        try {
            String result = redis.execute(CLAIM, new StringRedisSerializer(), new StringRedisSerializer(),
                    List.of(intent.key(), intent.messageKey(),intent.conversationKey()), intent.selectionHash(), intent.fingerprint(), intent.actionId(), intent.selection());
            if (result == null) { throw unavailable(); }
            return result;
        } catch (RuntimeException ex) { throw unavailable(); }
    }

    public void finish(Intent intent, String state) {
        if (!List.of("CREATING", "READY", "UNKNOWN", "NO_PROPOSAL").contains(state)) { throw new IllegalArgumentException("Invalid proposal state"); }
        try {
            String result = redis.execute(FINISH, new StringRedisSerializer(), new StringRedisSerializer(),
                    List.of(intent.key(),intent.conversationKey()), intent.fingerprint(), state,intent.actionId());
            if (!"OK".equals(result)) { throw unavailable(); }
        } catch (RuntimeException ex) { throw unavailable(); }
    }

    public void releaseConversation(Intent intent,String terminalActionId) {
        try {
            String result=redis.execute(RELEASE,new StringRedisSerializer(),new StringRedisSerializer(),List.of(intent.conversationKey()),terminalActionId);
            if(!"OK".equals(result)) throw unavailable();
        } catch(RuntimeException ex) { throw unavailable(); }
    }

    private static String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
    private BusinessException unavailable() { return new BusinessException(503, "提案意图状态暂不可用，请查询原提案，勿重复生成"); }
}
