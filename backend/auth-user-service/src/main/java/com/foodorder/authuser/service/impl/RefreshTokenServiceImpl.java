package com.foodorder.authuser.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.authuser.entity.User;
import com.foodorder.authuser.mapper.UserMapper;
import com.foodorder.authuser.security.JwtUtils;
import com.foodorder.authuser.service.RefreshTokenService;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

@Service
@Slf4j
public class RefreshTokenServiceImpl implements RefreshTokenService {
    private static final String REFRESH_TOKEN_KEY_PREFIX = "auth:refresh:";
    private static final String SESSION_KEY_PREFIX = "auth:sessions:";
    private static final String SESSION_POINTER_KEY_PREFIX = "auth:session-token:";
    private static final String FAMILY_KEY_PREFIX = "auth:refresh:family:";
    private static final String SPENT_KEY_PREFIX = "auth:refresh:spent:";
    private static final Pattern SHA256_PATTERN = Pattern.compile("[0-9a-fA-F]{64}");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder TOKEN_ENCODER = Base64.getUrlEncoder().withoutPadding();

    private static final DefaultRedisScript<String> CREATE_SCRIPT = new DefaultRedisScript<>(SessionIndexService.INDEX_LUA + """
            local indexType = redis.call('TYPE', KEYS[5]).ok
            if indexType ~= 'none' and indexType ~= 'zset' then return 'INVALID_INDEX' end
            if redis.call('EXISTS', KEYS[6]) == 1 then return 'REVOKED' end
            redis.call('SET', KEYS[1], ARGV[1], 'PX', ARGV[4])
            redis.call('SET', KEYS[2], ARGV[2], 'PX', ARGV[4])
            redis.call('SET', KEYS[3], ARGV[3], 'PX', ARGV[4])
            redis.call('SET', KEYS[4], 'active', 'PX', ARGV[4])
            indexSession(KEYS[5], ARGV[5], tonumber(ARGV[4]))
            return 'OK'
            """, String.class);

    /**
     * 一次 Redis 脚本完成 token 消费、session 指针更新和旧 token 重放处理。
     * 脚本不解析 JSON，而是用独立的 session pointer key 做并发比较；JSON 仍保留
     * 现有结构，便于旧数据双读迁移。
     */
    private static final DefaultRedisScript<String> ROTATE_SCRIPT = new DefaultRedisScript<>(SessionIndexService.INDEX_LUA + """
            local indexType = redis.call('TYPE', KEYS[8]).ok
            if indexType ~= 'none' and indexType ~= 'zset' then return 'INVALID_INDEX' end
            local familyState = redis.call('GET', KEYS[6])
            if familyState == 'revoked' or redis.call('EXISTS', KEYS[7]) == 1 then
                return 'REVOKED'
            end

            local oldValue = redis.call('GET', KEYS[1])
            if not oldValue then
                local spentFamily = redis.call('GET', KEYS[5])
                if spentFamily then
                    local currentHash = redis.call('GET', KEYS[3])
                    redis.call('SET', KEYS[6], 'revoked', 'PX', ARGV[6])
                    redis.call('SET', KEYS[7], '1', 'PX', ARGV[9])
                    redis.call('DEL', KEYS[2], KEYS[3])
                    redis.call('ZREM', KEYS[8], ARGV[10])
                    expireIndex(KEYS[8])
                    if currentHash and string.len(currentHash) > 0 then
                        redis.call('DEL', ARGV[8] .. currentHash)
                    end
                    return 'REUSE'
                end
                return 'MISSING'
            end

            -- Java 校验之后会话仍可能被吊销；必须在写回之前原子检查，不能重新创建已删除会话。
            if redis.call('EXISTS', KEYS[2]) == 0 then return 'MISSING' end

            local pointer = redis.call('GET', KEYS[3])
            if pointer and pointer ~= ARGV[1] then
                return 'MISMATCH'
            end

            redis.call('DEL', KEYS[1])
            redis.call('SET', KEYS[4], ARGV[2], 'PX', ARGV[6])
            redis.call('SET', KEYS[2], ARGV[3], 'PX', ARGV[6])
            redis.call('SET', KEYS[3], ARGV[4], 'PX', ARGV[6])
            redis.call('SET', KEYS[5], ARGV[7], 'PX', ARGV[6])
            redis.call('SET', KEYS[6], 'active', 'PX', ARGV[6])
            indexSession(KEYS[8], ARGV[10], tonumber(ARGV[6]))
            return 'OK'
            """, String.class);

    private final StringRedisTemplate redisTemplate;
    private final JwtUtils jwtUtils;
    private final UserMapper userMapper;
    private final TokenVersionServiceImpl tokenVersionService;
    private final ObjectMapper objectMapper;
    private final SessionIndexService sessionIndexService;

    @Value("${foodorder.auth.refresh-token-expiration:604800000}")
    private long refreshTokenExpiration;

    @Value("${foodorder.auth.refresh-token-absolute-expiration:2592000000}")
    private long refreshTokenAbsoluteExpiration;

    @Value("${jwt.expiration:86400000}")
    private long accessTokenExpiration;

    public RefreshTokenServiceImpl(
            StringRedisTemplate redisTemplate,
            JwtUtils jwtUtils,
            UserMapper userMapper,
            TokenVersionServiceImpl tokenVersionService,
            ObjectMapper objectMapper,
            SessionIndexService sessionIndexService
    ) {
        this.redisTemplate = redisTemplate;
        this.jwtUtils = jwtUtils;
        this.userMapper = userMapper;
        this.tokenVersionService = tokenVersionService;
        this.objectMapper = objectMapper;
        this.sessionIndexService = sessionIndexService;
    }

    @Override
    public String generateRefreshToken(Long userId, String sessionId, Map<String, Object> deviceInfo, String ip) {
        requireIdentity(userId, sessionId);
        long now = System.currentTimeMillis();
        long absoluteExpiresAt = safeAdd(now, positiveOrDefault(refreshTokenAbsoluteExpiration,
                refreshTokenExpiration));
        long ttl = ttlFor(now, absoluteExpiresAt);
        String refreshToken = randomToken();
        String tokenHash = sha256(refreshToken);
        String familyId = UUID.randomUUID().toString();

        Map<String, Object> tokenData = new HashMap<>();
        tokenData.put("userId", userId);
        tokenData.put("sessionId", sessionId);
        tokenData.put("tokenHash", tokenHash);
        tokenData.put("familyId", familyId);
        tokenData.put("tokenVersion", tokenVersionService.currentVersion(userId));
        tokenData.put("issuedAt", now);
        tokenData.put("absoluteExpiresAt", absoluteExpiresAt);

        Map<String, Object> sessionData = deviceInfo == null
                ? new HashMap<>()
                : new HashMap<>(deviceInfo);
        // refreshTokenId 保留字段名以兼容旧数据，但新值只保存摘要，不保存可直接使用的凭据。
        sessionData.put("refreshTokenId", tokenHash);
        sessionData.put("refreshTokenHash", tokenHash);
        sessionData.put("familyId", familyId);
        sessionData.put("ip", ip == null ? "0.0.0.0" : ip);
        sessionData.put("createdAt", now);
        sessionData.put("lastActiveAt", now);
        sessionData.put("absoluteExpiresAt", absoluteExpiresAt);

        String tokenKey = tokenKey(tokenHash);
        String sessionKey = sessionKey(userId, sessionId);
        String pointerKey = sessionPointerKey(userId, sessionId);
        String familyKey = familyKey(familyId);
        try {
            String created = redisTemplate.execute(CREATE_SCRIPT,
                    List.of(tokenKey, sessionKey, pointerKey, familyKey, SessionIndexService.indexKey(userId),
                            sessionRevocationKey(userId, sessionId)),
                    json(tokenData), json(sessionData), tokenHash, Long.toString(ttl), sessionId);
            if (!"OK".equals(created)) {
                throw new BusinessException(503, "认证状态暂不可用，请稍后再试");
            }
        } catch (DataAccessException | JsonProcessingException exception) {
            // 脚本提交后响应丢失时保留完整状态，凭据未交付给客户端会自然过期；不能只删会话留下索引。
            log.error("生成 refresh token 失败: userId={}, sessionId={}", userId, sessionId, exception);
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE.value(), "认证状态暂不可用，请稍后再试");
        }

        log.info("生成 refresh token: userId={}, sessionId={}, tokenFingerprint={}",
                userId, sessionId, fingerprint(tokenHash));
        return refreshToken;
    }

    @Override
    public Map<String, Object> validateAndRefresh(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            return null;
        }

        TokenLookup lookup = findToken(refreshToken);
        if (lookup == null) {
            handleSpentToken(refreshToken);
            log.warn("refresh token 不存在或已过期: tokenFingerprint={}", fingerprint(sha256(refreshToken)));
            return null;
        }

        Map<String, Object> tokenData;
        try {
            tokenData = readMap(lookup.json());
        } catch (Exception exception) {
            deleteQuietly(lookup.key());
            log.error("反序列化 refresh token 数据失败: tokenFingerprint={}", fingerprint(lookup.hash()), exception);
            return null;
        }
        if (tokenData == null) {
            deleteQuietly(lookup.key());
            return null;
        }

        Long userId = numberValue(tokenData.get("userId"));
        String sessionId = stringValue(tokenData.get("sessionId"));
        if (userId == null || !isValidSessionId(sessionId)) {
            revokeLookup(lookup, tokenData);
            return null;
        }

        String familyId = stringValue(tokenData.get("familyId"));
        if (!StringUtilsCompat.hasText(familyId)) {
            familyId = "legacy-" + lookup.hash();
        }
        long currentVersion = tokenVersionService.currentVersion(userId);
        Object issuedVersion = tokenData.get("tokenVersion");
        if (!(issuedVersion instanceof Number number) || number.longValue() != currentVersion) {
            revokeLookup(lookup, tokenData);
            return null;
        }

        long now = System.currentTimeMillis();
        Long storedAbsoluteExpiry = numberValue(tokenData.get("absoluteExpiresAt"));
        long absoluteExpiresAt = storedAbsoluteExpiry == null
                ? safeAdd(now, positiveOrDefault(refreshTokenAbsoluteExpiration, refreshTokenExpiration))
                : storedAbsoluteExpiry;
        if (absoluteExpiresAt <= now) {
            revokeLookup(lookup, tokenData);
            return null;
        }

        User user = userMapper.selectById(userId);
        if (user == null || user.getStatus() == null || user.getStatus() != 1) {
            revokeLookup(lookup, tokenData);
            return null;
        }

        String sessionKey = sessionKey(userId, sessionId);
        String sessionJson = redisTemplate.opsForValue().get(sessionKey);
        if (sessionJson == null) {
            revokeLookup(lookup, tokenData);
            return null;
        }

        Map<String, Object> sessionData;
        try {
            sessionData = readMap(sessionJson);
        } catch (Exception exception) {
            revokeLookup(lookup, tokenData);
            log.error("反序列化会话数据失败: userId={}, sessionId={}", userId, sessionId, exception);
            return null;
        }
        if (!sessionMatches(sessionData, refreshToken, lookup.hash())) {
            revokeLookup(lookup, tokenData);
            return null;
        }

        String familyState = redisTemplate.opsForValue().get(familyKey(familyId));
        if ("revoked".equals(familyState)) {
            revokeLookup(lookup, tokenData);
            return null;
        }

        String newRefreshToken = randomToken();
        String newHash = sha256(newRefreshToken);
        long ttl = ttlFor(now, absoluteExpiresAt);
        Map<String, Object> newTokenData = new HashMap<>(tokenData);
        newTokenData.put("tokenHash", newHash);
        newTokenData.put("familyId", familyId);
        newTokenData.put("issuedAt", now);
        newTokenData.put("absoluteExpiresAt", absoluteExpiresAt);

        Map<String, Object> newSessionData = new HashMap<>(sessionData);
        newSessionData.put("refreshTokenId", newHash);
        newSessionData.put("refreshTokenHash", newHash);
        newSessionData.put("familyId", familyId);
        newSessionData.put("lastActiveAt", now);
        newSessionData.put("absoluteExpiresAt", absoluteExpiresAt);

        String spentData;
        try {
            spentData = json(Map.of(
                    "userId", userId,
                    "sessionId", sessionId,
                    "familyId", familyId
            ));
        } catch (JsonProcessingException exception) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE.value(), "认证状态暂不可用，请稍后再试");
        }
        String rotationResult;
        try {
            rotationResult = redisTemplate.execute(
                    ROTATE_SCRIPT,
                    List.of(
                            lookup.key(),
                            sessionKey,
                            sessionPointerKey(userId, sessionId),
                            tokenKey(newHash),
                            spentKey(lookup.hash()),
                            familyKey(familyId),
                            sessionRevocationKey(userId, sessionId),
                            SessionIndexService.indexKey(userId)
                    ),
                    lookup.hash(),
                    json(newTokenData),
                    json(newSessionData),
                    newHash,
                    familyId,
                    Long.toString(ttl),
                    spentData,
                    REFRESH_TOKEN_KEY_PREFIX,
                    Long.toString(positiveOrDefault(accessTokenExpiration, 86_400_000L)),
                    sessionId
            );
        } catch (DataAccessException | JsonProcessingException exception) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE.value(), "认证状态暂不可用，请稍后再试");
        }

        if ("INVALID_INDEX".equals(rotationResult)) {
            // 索引异常没有消费旧凭据，恢复索引后仍可重试，不能误报为登录失效。
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE.value(), "认证状态暂不可用，请稍后再试");
        }
        if ("REUSE".equals(rotationResult)) {
            log.warn("检测到 refresh token 重放，已吊销会话: userId={}, sessionId={}, familyId={}",
                    userId, sessionId, familyId);
            return null;
        }
        if (!"OK".equals(rotationResult)) {
            // MISSING/REVOKED/MISMATCH 都不再给调用方可重试凭据。
            if ("MISMATCH".equals(rotationResult)) {
                revokeLookup(lookup, tokenData);
            }
            return null;
        }

        String accessToken = generateAccessToken(userId, user, currentVersion, sessionId);
        Map<String, Object> result = new HashMap<>();
        result.put("token", accessToken);
        result.put("refreshToken", newRefreshToken);
        result.put("userId", userId);
        result.put("username", user.getUsername());
        result.put("role", user.getRole());
        result.put("sessionId", sessionId);

        log.info("refresh token 轮换成功: userId={}, sessionId={}, tokenFingerprint={}",
                userId, sessionId, fingerprint(newHash));
        return result;
    }

    @Override
    public void revokeRefreshToken(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            return;
        }
        TokenLookup lookup = findToken(refreshToken);
        if (lookup == null) {
            // SessionService 新版本传的是摘要；即使 token 记录已经过期，也要清理可能残留的 key。
            if (SHA256_PATTERN.matcher(refreshToken).matches()) {
                deleteQuietly(tokenKey(refreshToken));
            }
            return;
        }

        Map<String, Object> tokenData;
        try {
            tokenData = readMap(lookup.json());
        } catch (Exception exception) {
            deleteQuietly(lookup.key());
            return;
        }
        revokeLookup(lookup, tokenData);
    }

    @Override
    public void revokeAllRefreshTokens(Long userId) {
        if (userId != null) {
            sessionIndexService.revokeAllSessions(userId);
        }
    }

    private String generateAccessToken(Long userId, User user, long tokenVersion, String sessionId) {
        String token = jwtUtils.generateToken(userId, user.getUsername(), user.getRole(), tokenVersion, sessionId);
        // 直接调用方的旧 mock/适配器可能还未实现五参数重载，保留降级调用。
        return token != null
                ? token
                : jwtUtils.generateToken(userId, user.getUsername(), user.getRole(), tokenVersion);
    }

    private void handleSpentToken(String refreshToken) {
        String spent = redisTemplate.opsForValue().get(spentKey(sha256(refreshToken)));
        if (spent == null) {
            return;
        }
        try {
            Map<String, Object> data = readMap(spent);
            Long userId = numberValue(data.get("userId"));
            String sessionId = stringValue(data.get("sessionId"));
            String familyId = stringValue(data.get("familyId"));
            if (userId != null && isValidSessionId(sessionId)) {
                if (familyId != null) {
                    setRevokedFamily(familyId, refreshTokenExpiration);
                }
                sessionIndexService.revokeSession(userId, sessionId);
                log.warn("检测到已消费 refresh token 重放: userId={}, sessionId={}", userId, sessionId);
            }
        } catch (Exception exception) {
            log.warn("解析 refresh token 重放标记失败", exception);
        }
    }

    private void revokeLookup(TokenLookup lookup, Map<String, Object> tokenData) {
        Long userId = tokenData == null ? null : numberValue(tokenData.get("userId"));
        String sessionId = tokenData == null ? null : stringValue(tokenData.get("sessionId"));
        String familyId = tokenData == null ? null : stringValue(tokenData.get("familyId"));
        deleteQuietly(lookup.key());
        if (userId != null && isValidSessionId(sessionId)) {
            if (familyId != null) {
                setRevokedFamily(familyId, refreshTokenExpiration);
            }
            sessionIndexService.revokeSession(userId, sessionId);
        }
    }

    private boolean sessionMatches(Map<String, Object> sessionData, String presentedToken, String presentedHash) {
        if (sessionData == null) {
            return false;
        }
        String storedHash = stringValue(sessionData.get("refreshTokenHash"));
        String storedId = stringValue(sessionData.get("refreshTokenId"));
        return matchesTokenReference(storedHash, presentedToken, presentedHash)
                || matchesTokenReference(storedId, presentedToken, presentedHash);
    }

    private boolean matchesTokenReference(String storedReference, String presentedToken, String presentedHash) {
        return StringUtilsCompat.hasText(storedReference)
                && (presentedHash.equalsIgnoreCase(storedReference) || presentedToken.equals(storedReference));
    }

    private TokenLookup findToken(String presentedToken) {
        String hash = sha256(presentedToken);
        String hashedKey = tokenKey(hash);
        String json = redisTemplate.opsForValue().get(hashedKey);
        if (json != null) {
            return new TokenLookup(hash, hashedKey, json);
        }

        // SessionService 传摘要时直接尝试摘要 key；避免对摘要再次 hash。
        if (SHA256_PATTERN.matcher(presentedToken).matches()) {
            String directKey = tokenKey(presentedToken);
            if (!directKey.equals(hashedKey)) {
                json = redisTemplate.opsForValue().get(directKey);
                if (json != null) {
                    return new TokenLookup(presentedToken.toLowerCase(), directKey, json);
                }
            }
        }

        // 双读旧版本 auth:refresh:{UUID}，首次成功刷新会迁移到摘要 key。
        String legacyKey = REFRESH_TOKEN_KEY_PREFIX + presentedToken;
        if (!legacyKey.equals(hashedKey)) {
            json = redisTemplate.opsForValue().get(legacyKey);
            if (json != null) {
                return new TokenLookup(hash, legacyKey, json);
            }
        }
        return null;
    }

    private Map<String, Object> readMap(String json) throws JsonProcessingException {
        return objectMapper.readValue(json, new TypeReference<>() {
        });
    }

    private String json(Object value) throws JsonProcessingException {
        return objectMapper.writeValueAsString(value);
    }

    private String tokenKey(String hash) {
        return REFRESH_TOKEN_KEY_PREFIX + hash;
    }

    private String sessionKey(Long userId, String sessionId) {
        return SESSION_KEY_PREFIX + userId + ":" + sessionId;
    }

    private String sessionPointerKey(Long userId, String sessionId) {
        return SESSION_POINTER_KEY_PREFIX + userId + ":" + sessionId;
    }

    private String familyKey(String familyId) {
        return FAMILY_KEY_PREFIX + familyId;
    }

    private String spentKey(String hash) {
        return SPENT_KEY_PREFIX + hash;
    }

    private String sessionRevocationKey(Long userId, String sessionId) {
        return SecurityConstants.SESSION_REVOCATION_KEY_PREFIX + userId + ":" + sessionId;
    }

    private void setRevokedFamily(String familyId, long ttl) {
        if (!StringUtilsCompat.hasText(familyId)) {
            return;
        }
        redisTemplate.opsForValue().set(familyKey(familyId), "revoked",
                positiveOrDefault(ttl, refreshTokenExpiration), TimeUnit.MILLISECONDS);
    }

    private void deleteQuietly(String... keys) {
        for (String key : keys) {
            if (key == null || key.isBlank()) {
                continue;
            }
            try {
                redisTemplate.delete(key);
            } catch (DataAccessException exception) {
                log.warn("删除认证状态失败: key={}", key, exception);
            }
        }
    }

    private String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return TOKEN_ENCODER.encodeToString(bytes);
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return java.util.HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 不可用", exception);
        }
    }

    private String fingerprint(String hash) {
        if (hash == null || hash.length() <= 12) {
            return hash;
        }
        return hash.substring(0, 12);
    }

    private void requireIdentity(Long userId, String sessionId) {
        if (userId == null || !isValidSessionId(sessionId)) {
            throw new BusinessException("会话标识无效");
        }
    }

    private boolean isValidSessionId(String sessionId) {
        return sessionId != null && !sessionId.isBlank() && sessionId.length() <= 128
                && sessionId.indexOf(':') < 0;
    }

    private Long numberValue(Object value) {
        return value instanceof Number number ? number.longValue() : null;
    }

    private String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private long ttlFor(long now, long absoluteExpiresAt) {
        long configured = positiveOrDefault(refreshTokenExpiration, 604_800_000L);
        long remaining = absoluteExpiresAt - now;
        return Math.max(1L, Math.min(configured, remaining));
    }

    private long positiveOrDefault(long value, long fallback) {
        return value > 0 ? value : fallback;
    }

    private long safeAdd(long left, long right) {
        if (right > Long.MAX_VALUE - left) {
            return Long.MAX_VALUE;
        }
        return left + right;
    }

    private record TokenLookup(String hash, String key, String json) {
    }

    /** Small local helper to avoid accepting whitespace-only security identifiers. */
    private static final class StringUtilsCompat {
        private StringUtilsCompat() {
        }

        private static boolean hasText(String value) {
            return value != null && !value.isBlank();
        }
    }
}
