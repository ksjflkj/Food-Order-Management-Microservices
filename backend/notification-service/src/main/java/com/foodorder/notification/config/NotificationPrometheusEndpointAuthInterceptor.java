package com.foodorder.notification.config;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.security.ManagementEndpointPaths;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

final class NotificationPrometheusEndpointAuthInterceptor implements HandlerInterceptor {
    private final NotificationManagementProperties properties;
    private final String basePath;

    NotificationPrometheusEndpointAuthInterceptor(NotificationManagementProperties properties, String basePath) {
        this.properties = properties;
        this.basePath = basePath;
    }

    @Override
    public boolean preHandle(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler
    ) {
        // 拦截器现在挂在整个 /actuator/** 上，health/info 必须在这里放行，否则探活集体 403。
        if (ManagementEndpointPaths.isPublicEndpoint(basePath, request.getRequestURI())) {
            return true;
        }
        String expectedToken = properties.getPrometheusToken();
        String providedToken = request.getHeader(SecurityConstants.MONITORING_TOKEN_HEADER);
        if (matches(providedToken, expectedToken)) {
            return true;
        }
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        return false;
    }

    private boolean matches(String providedToken, String expectedToken) {
        if (!StringUtils.hasText(providedToken) || !StringUtils.hasText(expectedToken)) {
            return false;
        }
        return MessageDigest.isEqual(
                expectedToken.getBytes(StandardCharsets.UTF_8),
                providedToken.getBytes(StandardCharsets.UTF_8)
        );
    }
}
