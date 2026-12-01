package com.foodorder.common.security;

import org.springframework.util.StringUtils;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 校验内部服务令牌（foodorder.internal-auth.token）的强度，与 {@link JwtSecretValidator} 对齐。
 * 该令牌仅用于服务间 Feign 调用；一旦弱化或泄漏，内部接口边界将失效，
 * 因此必须在启动时强制拒绝空值与已知弱默认值，避免运维照抄 .env.example 占位值。
 */
public final class InternalTokenValidator {
    private static final int MIN_TOKEN_LENGTH = 32;

    private InternalTokenValidator() {
    }

    public static void requireStrongToken(String token) {
        requireStrongToken(token, "INTERNAL_TOKEN");
    }

    private static void requireStrongToken(String token, String credentialName) {
        if (!StringUtils.hasText(token)) {
            throw new IllegalStateException(credentialName + " 必须通过环境变量或安全配置提供");
        }
        if (token.toLowerCase().contains("change-me")) {
            throw new IllegalStateException(credentialName + " 不能使用已知弱默认值");
        }
        if (token.length() < MIN_TOKEN_LENGTH) {
            throw new IllegalStateException(credentialName + " 至少 32 个字符");
        }
    }

    /**
     * Validates the pairwise credential configuration while allowing an
     * explicitly selected legacy rollout mode. Mapped credentials are always
     * validated even when the legacy token is enabled for other edges.
     */
    public static void requireValidConfiguration(InternalAuthProperties properties) {
        if (properties == null) {
            throw new IllegalStateException("内部鉴权配置不能为空");
        }

        Map<String, String> inbound = properties.getInboundTokens();
        Map<String, String> outbound = properties.getOutboundTokens();
        boolean hasInbound = hasConfiguredEntries(inbound);
        boolean hasOutbound = hasConfiguredEntries(outbound);

        if (properties.isLegacySharedTokenEnabled()) {
            requireStrongToken(properties.getToken());
        }

        if ((hasInbound || hasOutbound) && !StringUtils.hasText(properties.getServiceName())) {
            throw new IllegalStateException(
                    "foodorder.internal-auth.service-name 必须在启用调用方/目标映射时提供"
            );
        }

        Set<String> seenTokens = new HashSet<>();
        validateMappedTokens("inbound-tokens", inbound, seenTokens);
        validateMappedTokens("outbound-tokens", outbound, seenTokens);

        if (StringUtils.hasText(properties.getToken())
                && sharesToken(properties.getToken(), inbound, outbound)) {
            throw new IllegalStateException("映射 token 不能复用 INTERNAL_TOKEN");
        }
    }

    static boolean hasConfiguredEntries(Map<String, String> tokens) {
        return tokens != null && !tokens.isEmpty();
    }

    private static void validateMappedTokens(
            String propertyName,
            Map<String, String> tokens,
            Set<String> seenTokens
    ) {
        if (tokens == null) {
            return;
        }
        for (Map.Entry<String, String> entry : tokens.entrySet()) {
            if (!StringUtils.hasText(entry.getKey())) {
                throw new IllegalStateException(propertyName + " 包含空的服务名");
            }
            if (!StringUtils.hasText(entry.getValue())) {
                throw new IllegalStateException(propertyName + " 的服务 " + entry.getKey() + " 未配置 token");
            }
            requireStrongToken(
                    entry.getValue(),
                    "foodorder.internal-auth." + propertyName + "[" + entry.getKey() + "]"
            );
            if (!seenTokens.add(entry.getValue())) {
                throw new IllegalStateException(propertyName + " 不允许复用同一个 token");
            }
        }
    }

    private static boolean sharesToken(
            String legacyToken,
            Map<String, String> inbound,
            Map<String, String> outbound
    ) {
        return inbound.values().stream().anyMatch(legacyToken::equals)
                || outbound.values().stream().anyMatch(legacyToken::equals);
    }
}
