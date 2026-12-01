package com.foodorder.authuser.security;

import com.foodorder.common.exception.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Cookie 驱动认证写接口的来源校验。
 *
 * <p>浏览器会自动携带 HttpOnly refresh cookie，因此不能只依赖调用方是否知道 token。
 * SameSite=Strict 是第一层；这里再校验 Origin/Referer，阻断来自其他站点的刷新和登出请求。
 * 无 Origin/Referer 的原生客户端默认继续兼容，生产环境可用 origin-required 强制收紧。</p>
 */
@Component
public class AuthOriginValidator {
    private final boolean enabled;
    private final boolean originRequired;
    private final Set<String> allowedOrigins;

    public AuthOriginValidator(
            @Value("${foodorder.auth.origin-validation-enabled:true}") boolean enabled,
            @Value("${foodorder.auth.origin-required:false}") boolean originRequired,
            @Value("${foodorder.auth.allowed-origins:}") String[] allowedOrigins
    ) {
        this.enabled = enabled;
        this.originRequired = originRequired;
        this.allowedOrigins = Arrays.stream(allowedOrigins == null ? new String[0] : allowedOrigins)
                .filter(StringUtils::hasText)
                .map(AuthOriginValidator::normalizeConfiguredOrigin)
                .collect(Collectors.toUnmodifiableSet());
        if (this.allowedOrigins.contains("*")) {
            throw new IllegalStateException("认证 Cookie 接口不允许配置通配 Origin");
        }
    }

    public void validate(HttpServletRequest request) {
        if (!enabled || request == null) {
            return;
        }

        String requestOrigin = originHeader(request);
        if (!StringUtils.hasText(requestOrigin)) {
            requestOrigin = refererOrigin(request.getHeader("Referer"));
        }
        if (!StringUtils.hasText(requestOrigin)) {
            if (originRequired) {
                reject();
            }
            return;
        }

        String normalized = normalizeRequestOrigin(requestOrigin);
        if (!allowedOrigins.contains(normalized)) {
            reject();
        }
    }

    private String originHeader(HttpServletRequest request) {
        String origin = request.getHeader("Origin");
        if (StringUtils.hasText(origin) && "null".equalsIgnoreCase(origin.trim())) {
            // An explicit null origin is produced by sandboxed/file documents and
            // is not evidence of the configured first-party application. Treat it
            // differently from a genuinely absent header so it cannot bypass the
            // optional native-client compatibility path.
            reject();
        }
        if (!StringUtils.hasText(origin)) {
            return null;
        }
        return origin;
    }

    private String refererOrigin(String referer) {
        if (!StringUtils.hasText(referer)) {
            return null;
        }
        try {
            URI uri = new URI(referer.trim());
            if (uri.getRawUserInfo() != null) {
                reject();
            }
            return canonicalOrigin(uri);
        } catch (URISyntaxException exception) {
            reject();
            return null;
        }
    }

    private static String normalizeConfiguredOrigin(String origin) {
        if ("*".equals(origin.trim())) {
            return "*";
        }
        try {
            URI uri = new URI(origin.trim());
            // Be lenient only for the common human-entered trailing slash in
            // configuration. An actual Origin header is required to be an origin
            // (scheme + host + optional port) and is handled strictly below.
            if (StringUtils.hasText(uri.getRawPath()) && !"/".equals(uri.getRawPath())) {
                throw new IllegalArgumentException("配置的 Origin 不能包含路径");
            }
            if (uri.getRawUserInfo() != null || StringUtils.hasText(uri.getRawQuery())
                    || StringUtils.hasText(uri.getRawFragment())) {
                throw new IllegalArgumentException("配置的 Origin 不得包含用户信息、查询参数或片段");
            }
            return canonicalOrigin(uri);
        } catch (URISyntaxException | IllegalArgumentException exception) {
            throw new IllegalStateException("认证允许来源配置无效: " + origin, exception);
        }
    }

    private static String normalizeRequestOrigin(String origin) {
        try {
            URI uri = new URI(origin.trim());
            if (StringUtils.hasText(uri.getRawPath()) || uri.getRawUserInfo() != null
                    || StringUtils.hasText(uri.getRawQuery())
                    || StringUtils.hasText(uri.getRawFragment())) {
                throw new IllegalArgumentException("非法 Origin");
            }
            return canonicalOrigin(uri);
        } catch (URISyntaxException | IllegalArgumentException exception) {
            throw new BusinessException(403, "请求来源不受信任");
        }
    }

    private static String canonicalOrigin(URI uri) {
        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (!("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                || !StringUtils.hasText(host)) {
            throw new IllegalArgumentException("非法 Origin");
        }
        int port = uri.getPort();
        boolean defaultPort = port < 0
                || ("http".equalsIgnoreCase(scheme) && port == 80)
                || ("https".equalsIgnoreCase(scheme) && port == 443);
        return scheme.toLowerCase(Locale.ROOT) + "://" + host.toLowerCase(Locale.ROOT)
                + (defaultPort ? "" : ":" + port);
    }

    private static void reject() {
        throw new BusinessException(403, "请求来源不受信任");
    }
}
