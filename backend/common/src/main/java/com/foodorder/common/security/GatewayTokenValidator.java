package com.foodorder.common.security;

import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;

public final class GatewayTokenValidator {
    private static final int MIN_TOKEN_LENGTH = 32;
    private static final Pattern SHA_256_PATTERN = Pattern.compile("[0-9a-fA-F]{64}");
    private static final byte[] KNOWN_WEAK_DEFAULT_HASH = sha256(
            "change-me-gateway-token-at-least-32-chars"
    );

    private GatewayTokenValidator() {
    }

    public static void requireStrongToken(String token) {
        if (!StringUtils.hasText(token)) {
            throw new IllegalStateException("GATEWAY_TOKEN 必须通过环境变量或安全配置提供");
        }
        if (token.toLowerCase().contains("change-me")) {
            throw new IllegalStateException("GATEWAY_TOKEN 不能使用已知弱默认值");
        }
        if (token.length() < MIN_TOKEN_LENGTH) {
            throw new IllegalStateException("GATEWAY_TOKEN 至少 32 个字符");
        }
    }

    public static void requireValidTokenHash(String tokenHash) {
        if (!StringUtils.hasText(tokenHash)) {
            throw new IllegalStateException("GATEWAY_TOKEN_SHA256 必须通过环境变量或安全配置提供");
        }
        if (!SHA_256_PATTERN.matcher(tokenHash).matches()) {
            throw new IllegalStateException("GATEWAY_TOKEN_SHA256 必须是 64 位十六进制 SHA-256 摘要");
        }
        if (MessageDigest.isEqual(parseTokenHash(tokenHash), KNOWN_WEAK_DEFAULT_HASH)) {
            throw new IllegalStateException("GATEWAY_TOKEN_SHA256 不能对应已知弱默认值");
        }
    }

    static byte[] sha256(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("当前运行环境不支持 SHA-256", e);
        }
    }

    static byte[] parseTokenHash(String tokenHash) {
        return HexFormat.of().parseHex(tokenHash);
    }
}
