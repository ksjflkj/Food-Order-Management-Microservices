package com.foodorder.common.security;

import org.springframework.beans.factory.InitializingBean;

/**
 * 启动时校验内部令牌配置。兼容模式下会校验旧共享令牌；映射模式下
 * 会逐项校验 caller/target token，避免弱令牌或重复凭据带病上线。
 */
public class InternalTokenStartupValidator implements InitializingBean {
    private final InternalAuthProperties properties;

    public InternalTokenStartupValidator(InternalAuthProperties properties) {
        this.properties = properties;
    }

    @Override
    public void afterPropertiesSet() {
        InternalTokenValidator.requireValidConfiguration(properties);
    }
}
