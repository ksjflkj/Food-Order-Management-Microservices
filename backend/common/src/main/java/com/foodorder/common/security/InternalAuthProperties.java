package com.foodorder.common.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import lombok.Getter;
import lombok.Setter;

import java.util.LinkedHashMap;
import java.util.Map;

@ConfigurationProperties(prefix = "foodorder.internal-auth")
@Getter
@Setter
public class InternalAuthProperties {
    /**
     * Legacy site-wide token. It is only accepted when no inbound matrix is
     * configured, or for an unmapped outbound target when the compatibility
     * switch is enabled.
     */
    private String token;

    /** Logical service identity placed on outbound internal requests. */
    private String serviceName;

    /**
     * 旧共享令牌的兼容开关，**默认关闭**。
     *
     * <p>29 条 Feign 边已全部配上 pairwise 令牌，兼容模式不再是常态。默认留 true 会抵消整个矩阵的
     * 收敛效果：只要某个服务的 inbound 矩阵为空，单一 {@code INTERNAL_TOKEN} 泄露就重新变成横向
     * 移动的万能钥匙 —— 正是矩阵要解决的问题。默认 false 之后，漏配的表现是 outbound 抛异常或
     * inbound 403（能立刻发现），而不是静默退回弱模型。
     *
     * <p>仍需兼容的部署显式设 {@code INTERNAL_TOKEN_LEGACY_ENABLED=true}。
     */
    private boolean legacySharedTokenEnabled = false;

    /** caller service name -> token accepted by this service. */
    private Map<String, String> inboundTokens = new LinkedHashMap<>();

    /** target service name -> token used by this service. */
    private Map<String, String> outboundTokens = new LinkedHashMap<>();

}
