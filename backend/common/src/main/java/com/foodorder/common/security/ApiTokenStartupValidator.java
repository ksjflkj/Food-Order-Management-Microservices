package com.foodorder.common.security;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.util.StringUtils;

import java.security.MessageDigest;
import java.util.Map;

public class ApiTokenStartupValidator implements InitializingBean {
    private final InternalAuthProperties internalProperties;
    private final GatewayAuthProperties gatewayProperties;

    public ApiTokenStartupValidator(
            InternalAuthProperties internalProperties,
            GatewayAuthProperties gatewayProperties
    ) {
        this.internalProperties = internalProperties;
        this.gatewayProperties = gatewayProperties;
    }

    @Override
    public void afterPropertiesSet() {
        String internalToken = internalProperties.getToken();
        String gatewayTokenHash = gatewayProperties.getTokenSha256();
        InternalTokenValidator.requireValidConfiguration(internalProperties);
        GatewayTokenValidator.requireValidTokenHash(gatewayTokenHash);
        if (StringUtils.hasText(internalToken)
                && MessageDigest.isEqual(
                GatewayTokenValidator.sha256(internalToken),
                GatewayTokenValidator.parseTokenHash(gatewayTokenHash)
        )) {
            throw new IllegalStateException("GATEWAY_TOKEN 不能与 INTERNAL_TOKEN 相同");
        }
        rejectMappedGatewayToken(internalProperties.getInboundTokens(), gatewayTokenHash);
        rejectMappedGatewayToken(internalProperties.getOutboundTokens(), gatewayTokenHash);
    }

    private void rejectMappedGatewayToken(Map<String, String> mappedTokens, String gatewayTokenHash) {
        if (mappedTokens == null) {
            return;
        }
        byte[] gatewayHash = GatewayTokenValidator.parseTokenHash(gatewayTokenHash);
        for (String mappedToken : mappedTokens.values()) {
            if (StringUtils.hasText(mappedToken)
                    && MessageDigest.isEqual(
                    GatewayTokenValidator.sha256(mappedToken),
                    gatewayHash
            )) {
                throw new IllegalStateException("GATEWAY_TOKEN 不能与内部映射 token 相同");
            }
        }
    }
}
