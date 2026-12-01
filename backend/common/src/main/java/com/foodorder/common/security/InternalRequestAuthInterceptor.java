package com.foodorder.common.security;

import com.foodorder.common.constant.SecurityConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.ServletRequestPathUtils;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

public class InternalRequestAuthInterceptor implements HandlerInterceptor {
    private static final PathPattern API_PATH = PathPatternParser.defaultInstance.parse("/api/**");
    private static final PathPattern INTERNAL_PATH = PathPatternParser.defaultInstance.parse("/internal/**");

    private final InternalAuthProperties internalProperties;
    private final GatewayAuthProperties gatewayProperties;

    public InternalRequestAuthInterceptor(
            InternalAuthProperties internalProperties,
            GatewayAuthProperties gatewayProperties
    ) {
        this.internalProperties = internalProperties;
        this.gatewayProperties = gatewayProperties;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // 与 MVC 选择 handler 使用同一份分段路径，保留编码、路径参数和 context path 的解析语义。
        PathContainer path = (ServletRequestPathUtils.hasParsedRequestPath(request)
                ? ServletRequestPathUtils.getParsedRequestPath(request)
                : ServletRequestPathUtils.parseAndCache(request)).pathWithinApplication();
        if (INTERNAL_PATH.matches(path)) {
            return requireInternalToken(request, response);
        }
        if (API_PATH.matches(path)) {
            return requireGatewayToken(
                    request.getHeader(SecurityConstants.GATEWAY_TOKEN_HEADER),
                    response
            );
        }
        // 此拦截器只注册到受保护路径；配置与分类不一致时不能静默放行。
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        return false;
    }

    private boolean requireInternalToken(HttpServletRequest request, HttpServletResponse response) {
        Map<String, String> inboundTokens = internalProperties.getInboundTokens();
        if (InternalTokenValidator.hasConfiguredEntries(inboundTokens)) {
            String caller = request.getHeader(SecurityConstants.INTERNAL_CALLER_HEADER);
            String expectedToken = findToken(inboundTokens, caller);
            String providedToken = request.getHeader(SecurityConstants.INTERNAL_TOKEN_HEADER);
            if (matchesConfiguredToken(providedToken, expectedToken)) {
                return true;
            }
            // Once an inbound matrix exists, an unknown caller or a shared
            // legacy token is always rejected. This keeps the protected target
            // strict even while the caller's other edges migrate.
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return false;
        }
        if (internalProperties.isLegacySharedTokenEnabled()) {
            return requireToken(
                    request.getHeader(SecurityConstants.INTERNAL_TOKEN_HEADER),
                    internalProperties.getToken(),
                    response
            );
        }
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        return false;
    }

    private String findToken(Map<String, String> tokens, String serviceName) {
        if (!StringUtils.hasText(serviceName)) {
            return null;
        }
        String direct = tokens.get(serviceName);
        if (StringUtils.hasText(direct)) {
            return direct;
        }
        return tokens.entrySet().stream()
                .filter(entry -> serviceName.equalsIgnoreCase(entry.getKey()))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(null);
    }

    private boolean requireToken(String providedToken, String expectedToken, HttpServletResponse response) {
        if (matchesConfiguredToken(providedToken, expectedToken)) {
            return true;
        }
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        return false;
    }

    private boolean requireGatewayToken(String providedToken, HttpServletResponse response) {
        String expectedTokenHash = gatewayProperties.getTokenSha256();
        if (StringUtils.hasText(providedToken)
                && StringUtils.hasText(expectedTokenHash)
                && MessageDigest.isEqual(
                        GatewayTokenValidator.sha256(providedToken),
                        parseTokenHash(expectedTokenHash)
                )) {
            return true;
        }
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        return false;
    }

    private byte[] parseTokenHash(String tokenHash) {
        try {
            return GatewayTokenValidator.parseTokenHash(tokenHash);
        } catch (IllegalArgumentException e) {
            return new byte[0];
        }
    }

    private boolean matchesConfiguredToken(String providedToken, String expectedToken) {
        if (!StringUtils.hasText(expectedToken) || !StringUtils.hasText(providedToken)) {
            return false;
        }
        byte[] expected = expectedToken.getBytes(StandardCharsets.UTF_8);
        byte[] provided = providedToken.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(expected, provided);
    }
}
