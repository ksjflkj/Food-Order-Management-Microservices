package com.foodorder.common.security;

import com.foodorder.common.constant.SecurityConstants;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import feign.Target;
import org.springframework.util.StringUtils;

import java.util.Map;

/**
 * Adds the credential for the concrete Feign target. A mapped configuration
 * never falls back to the legacy site-wide token unless explicitly enabled.
 */
public final class InternalTokenRequestInterceptor implements RequestInterceptor {
    private final InternalAuthProperties properties;
    private final String callerServiceName;

    public InternalTokenRequestInterceptor(InternalAuthProperties properties, String callerServiceName) {
        this.properties = properties;
        this.callerServiceName = callerServiceName;
    }

    @Override
    public void apply(RequestTemplate template) {
        removeHeaderIgnoreCase(template, SecurityConstants.INTERNAL_TOKEN_HEADER);
        removeHeaderIgnoreCase(template, SecurityConstants.INTERNAL_CALLER_HEADER);

        Map<String, String> outboundTokens = properties.getOutboundTokens();
        if (InternalTokenValidator.hasConfiguredEntries(outboundTokens)) {
            String targetServiceName = targetServiceName(template);
            String token = findToken(outboundTokens, targetServiceName);
            if (!StringUtils.hasText(token)) {
                if (properties.isLegacySharedTokenEnabled()
                        && StringUtils.hasText(properties.getToken())) {
                    addHeaders(template, properties.getToken());
                    return;
                }
                throw new IllegalStateException(
                        "未配置目标服务 " + targetServiceName + " 的内部调用 token"
                );
            }
            addHeaders(template, token);
            return;
        }

        if (properties.isLegacySharedTokenEnabled()) {
            if (StringUtils.hasText(properties.getToken())) {
                addHeaders(template, properties.getToken());
            }
            return;
        }

        throw new IllegalStateException(
                "内部 legacy token 已关闭且未配置目标服务 token；拒绝发送未认证请求"
        );
    }

    private void removeHeaderIgnoreCase(RequestTemplate template, String headerName) {
        template.headers().keySet().stream()
                .filter(existing -> headerName.equalsIgnoreCase(existing))
                .toList()
                .forEach(template::removeHeader);
    }

    private void addHeaders(RequestTemplate template, String token) {
        template.header(SecurityConstants.INTERNAL_TOKEN_HEADER, token);
        if (StringUtils.hasText(callerServiceName)) {
            template.header(SecurityConstants.INTERNAL_CALLER_HEADER, callerServiceName);
        }
    }

    private String targetServiceName(RequestTemplate template) {
        Target<?> target = template.feignTarget();
        if (target != null && StringUtils.hasText(target.name())) {
            return target.name();
        }
        throw new IllegalStateException(
                "无法确定 Feign 目标服务；请使用带 name 的 @FeignClient 或显式配置目标 token"
        );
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
                .filter(StringUtils::hasText)
                .findFirst()
                .orElse(null);
    }
}
