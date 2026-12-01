package com.foodorder.notification.config;

import com.foodorder.common.security.GatewayAuthProperties;
import com.foodorder.common.security.InternalAuthProperties;
import com.foodorder.common.security.ManagementEndpointPaths;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.handler.MappedInterceptor;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;

/**
 * 本服务 Actuator 端点的鉴权边界：{@code health} / {@code info} 公开，其余一律要
 * {@code X-Monitoring-Token}。判定口径与网关一致，共享实现见
 * {@link ManagementEndpointPaths}——那里也写了为什么安全默认必须是「白名单公开、其余要令牌」，
 * 而不是原来的「只守 /actuator/prometheus 一条」。
 *
 * <p>属性名和环境变量仍叫 {@code prometheus-token}：它已经写进 {@code .env.example}、CI 和
 * Prometheus 抓取配置，改名要同步多处且对安全性没有增益。名字窄于用途，注释在此说明。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(NotificationManagementProperties.class)
public class NotificationPrometheusEndpointSecurityConfig {
    private static final int MIN_TOKEN_LENGTH = 32;

    @Bean
    NotificationPrometheusEndpointAuthInterceptor notificationPrometheusEndpointAuthInterceptor(
            NotificationManagementProperties properties,
            @Value("${management.endpoints.web.base-path:/actuator}") String basePath
    ) {
        return new NotificationPrometheusEndpointAuthInterceptor(
                properties, ManagementEndpointPaths.normalizeBasePath(basePath));
    }

    /**
     * 必须声明成 {@link MappedInterceptor} bean，**不能**用 {@code WebMvcConfigurer.addInterceptors}。
     * Actuator 端点由 {@code WebMvcEndpointHandlerMapping} 独立派发，不走应用自己的
     * {@code RequestMappingHandlerMapping}；它继承拦截器的唯一途径是
     * {@code AbstractHandlerMapping.detectMappedInterceptors}，而那个方法只从容器里捡
     * {@code MappedInterceptor} 类型的 bean。走 {@code addInterceptors} 注册的拦截器
     * 只会留在 MVC 自己的映射里，对 {@code /actuator/**} 完全不生效 —— 校验看着配了，实际是裸奔。
     */
    @Bean
    MappedInterceptor notificationPrometheusEndpointAuthMappedInterceptor(
            NotificationPrometheusEndpointAuthInterceptor interceptor,
            @Value("${management.endpoints.web.base-path:/actuator}") String basePath
    ) {
        return new MappedInterceptor(
                ManagementEndpointPaths.interceptorPatterns(
                        ManagementEndpointPaths.normalizeBasePath(basePath)),
                interceptor);
    }

    @Bean
    InitializingBean notificationPrometheusEndpointTokenValidator(
            NotificationManagementProperties properties,
            InternalAuthProperties internalAuthProperties,
            GatewayAuthProperties gatewayAuthProperties,
            @Value("${management.endpoints.web.exposure.include:}") String exposedEndpoints
    ) {
        return () -> {
            if (!ManagementEndpointPaths.exposesGuardedEndpoint(exposedEndpoints)) {
                return;
            }
            String token = properties.getPrometheusToken();
            requireStrongToken(token);
            rejectReuse(token, internalAuthProperties, gatewayAuthProperties);
        };
    }

    private static void requireStrongToken(String token) {
        if (!StringUtils.hasText(token)) {
            throw new IllegalStateException(
                    "NOTIFICATION_MANAGEMENT_PROMETHEUS_TOKEN 必须在暴露 health/info 之外的管理端点时配置"
            );
        }
        if (token.toLowerCase().contains("change-me")) {
            throw new IllegalStateException(
                    "NOTIFICATION_MANAGEMENT_PROMETHEUS_TOKEN 不能使用已知弱默认值"
            );
        }
        if (token.length() < MIN_TOKEN_LENGTH) {
            throw new IllegalStateException(
                    "NOTIFICATION_MANAGEMENT_PROMETHEUS_TOKEN 至少 32 个字符"
            );
        }
    }

    private static void rejectReuse(
            String monitoringToken,
            InternalAuthProperties internalProperties,
            GatewayAuthProperties gatewayProperties
    ) {
        if (internalProperties != null
                && (same(monitoringToken, internalProperties.getToken())
                || containsSame(monitoringToken, internalProperties.getInboundTokens())
                || containsSame(monitoringToken, internalProperties.getOutboundTokens()))) {
            throw new IllegalStateException(
                    "NOTIFICATION_MANAGEMENT_PROMETHEUS_TOKEN 不能与 INTERNAL_TOKEN 或内部映射 token 相同"
            );
        }
        if (gatewayProperties != null && sameGatewayToken(
                monitoringToken, gatewayProperties.getTokenSha256())) {
            throw new IllegalStateException(
                    "NOTIFICATION_MANAGEMENT_PROMETHEUS_TOKEN 不能与 GATEWAY_TOKEN 相同"
            );
        }
    }

    private static boolean containsSame(String monitoringToken, Map<String, String> tokens) {
        return tokens != null && tokens.values().stream()
                .anyMatch(token -> same(monitoringToken, token));
    }

    private static boolean sameGatewayToken(String monitoringToken, String gatewayTokenHash) {
        if (!StringUtils.hasText(gatewayTokenHash) || gatewayTokenHash.length() != 64) {
            return false;
        }
        try {
            return MessageDigest.isEqual(
                    sha256(monitoringToken), HexFormat.of().parseHex(gatewayTokenHash));
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private static byte[] sha256(String token) {
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("当前运行环境不支持 SHA-256", exception);
        }
    }

    private static boolean same(String left, String right) {
        if (!StringUtils.hasText(left) || !StringUtils.hasText(right)) {
            return false;
        }
        return MessageDigest.isEqual(
                left.getBytes(StandardCharsets.UTF_8),
                right.getBytes(StandardCharsets.UTF_8)
        );
    }
}
