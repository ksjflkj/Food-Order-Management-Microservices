package com.foodorder.authuser.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Arrays;

/**
 * 本地联调时把手机验证码写进日志。
 *
 * <p>仓库没有短信通道，{@link CaptchaServiceImpl#sendCode} 只把码存进 Redis，手工走注册、改绑手机、
 * 重置密码时看不到码。回显出来的码能直接重置对应手机号的密码，等同口令，所以要两个条件同时成立：
 * 显式激活 {@code local} profile，并设置 {@code foodorder.auth.local-code-echo-enabled=true}。
 *
 * <p>只开开关、没有 profile 时启动失败而不是静默忽略：静默忽略会让人以为开关坏了，
 * 下一步往往就是把 profile 这道门拆掉。profile 只认显式激活的，不认 {@code spring.profiles.default}，
 * 避免某个环境把默认 profile 设成 local 后无意中满足条件。
 *
 * <p>脚本化验收（{@code scripts/test-auth-flow.ps1}）直接从 Redis 取码，不依赖这里。
 */
@Slf4j
@Component
public class LocalVerificationCodeEcho {
    static final String LOCAL_PROFILE = "local";
    static final String ENABLED_PROPERTY = "foodorder.auth.local-code-echo-enabled";

    private final boolean enabled;

    @Autowired
    public LocalVerificationCodeEcho(
            @Value("${" + ENABLED_PROPERTY + ":false}") boolean requested,
            Environment environment
    ) {
        this(requested, Arrays.asList(environment.getActiveProfiles()).contains(LOCAL_PROFILE));
    }

    LocalVerificationCodeEcho(boolean requested, boolean localProfileActive) {
        if (requested && !localProfileActive) {
            throw new IllegalStateException(
                    ENABLED_PROPERTY + "=true 只能在显式激活 " + LOCAL_PROFILE + " profile 时使用");
        }
        this.enabled = requested;
        if (enabled) {
            log.warn("本地验证码回显已开启：手机验证码会以明文写入日志，只用于本机联调");
        }
    }

    static LocalVerificationCodeEcho disabled() {
        return new LocalVerificationCodeEcho(false, false);
    }

    void echo(String phone, String code) {
        if (enabled) {
            log.warn("本地验证码回显: phone={}, code={}", phone, code);
        }
    }
}
