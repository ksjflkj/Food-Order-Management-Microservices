package com.foodorder.authuser.security;

import com.foodorder.common.security.JwtSecretValidator;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.UUID;

import javax.crypto.SecretKey;

@Component
public class JwtUtils {
    @Value("${jwt.secret}")
    private String secret;

    @Value("${jwt.expiration}")
    private Long expiration;

    @PostConstruct
    void validateConfiguration() {
        JwtSecretValidator.requireStrongSecret(secret);
        if (expiration == null || expiration <= 0) {
            throw new IllegalStateException("jwt.expiration 必须大于 0");
        }
    }

    private SecretKey getSignKey() {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    public String generateToken(Long userId, String username, String role) {
        return generateToken(userId, username, role, 0L);
    }

    public String generateToken(Long userId, String username, String role, Long tokenVersion) {
        return generateToken(userId, username, role, tokenVersion, null);
    }

    /**
     * 生成绑定到登录会话的 access token。
     *
     * <p>保留四参数重载是为了兼容旧调用方；新登录流程应传入 sessionId，
     * 这样单设备撤销可以精确关联到该设备，而不必吊销用户的所有设备。</p>
     */
    public String generateToken(
            Long userId,
            String username,
            String role,
            Long tokenVersion,
            String sessionId
    ) {
        var builder = Jwts.builder()
                .subject(username)
                .claim("userId", userId)
                .claim("role", role)
                .claim("tokenVersion", tokenVersion == null ? 0L : tokenVersion)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + expiration));
        if (sessionId != null && !sessionId.isBlank()) {
            builder.claim("sid", sessionId);
        }
        return builder.signWith(getSignKey(), Jwts.SIG.HS256).compact();
    }

    /**
     * 游客 token 的 subject 必须不可预测：ai-chat 以 X-Username 为会话历史的键，
     * 可猜测的 subject 等于可读取他人游客会话。用随机 UUID 而非时间戳。
     */
    public String generateGuestToken() {
        String guestSubject = "guest_" + UUID.randomUUID().toString().replace("-", "");
        return Jwts.builder()
                .subject(guestSubject)
                .claim("role", "GUEST")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 2 * 60 * 60 * 1000L))
                .signWith(getSignKey(), Jwts.SIG.HS256)
                .compact();
    }

    public Claims parseToken(String token) {
        return Jwts.parser()
                .verifyWith(getSignKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public String getUsername(String token) {
        return parseToken(token).getSubject();
    }

    public String getRole(String token) {
        return parseToken(token).get("role", String.class);
    }

    public Long getUserId(String token) {
        Number userId = parseToken(token).get("userId", Number.class);
        return userId == null ? null : userId.longValue();
    }

    public String getSessionId(String token) {
        String sessionId = parseToken(token).get("sid", String.class);
        if (sessionId == null || sessionId.isBlank() || sessionId.indexOf(':') >= 0) {
            return null;
        }
        return sessionId;
    }

    public boolean isTokenValid(String token) {
        try {
            parseToken(token);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public String getTokenFromRequest(HttpServletRequest request) {
        String bearerToken = request.getHeader("Authorization");
        if (bearerToken != null && bearerToken.startsWith("Bearer ")) {
            return bearerToken.substring(7);
        }
        return null;
    }
}
