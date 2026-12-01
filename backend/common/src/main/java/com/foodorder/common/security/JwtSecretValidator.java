package com.foodorder.common.security;

import org.springframework.util.StringUtils;

import java.util.Set;

public final class JwtSecretValidator {
    private static final int MIN_SECRET_LENGTH = 32;
    private static final Set<String> WEAK_SECRETS = Set.of(
            "foodorder-dev-secret-key-change-me-1234567890",
            "foodorder-jwt-secret-2026-local-dev-key"
    );

    private JwtSecretValidator() {
    }

    public static void requireStrongSecret(String secret) {
        if (!StringUtils.hasText(secret)) {
            throw new IllegalStateException("JWT_SECRET 必须通过环境变量或安全配置提供");
        }
        if (WEAK_SECRETS.contains(secret) || secret.toLowerCase().contains("change-me")) {
            throw new IllegalStateException("JWT_SECRET 不能使用已知弱默认值");
        }
        if (secret.length() < MIN_SECRET_LENGTH) {
            throw new IllegalStateException("JWT_SECRET 至少 32 个字符");
        }
    }
}
