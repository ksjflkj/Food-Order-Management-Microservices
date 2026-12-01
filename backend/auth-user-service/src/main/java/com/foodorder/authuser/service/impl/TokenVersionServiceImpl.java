package com.foodorder.authuser.service.impl;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@Slf4j
public class TokenVersionServiceImpl {
    private final StringRedisTemplate redisTemplate;
    private final SessionIndexService sessionIndexService;

    public TokenVersionServiceImpl(StringRedisTemplate redisTemplate, SessionIndexService sessionIndexService) {
        this.redisTemplate = redisTemplate;
        this.sessionIndexService = sessionIndexService;
    }

    /**
     * 读不到吊销版本时**不签发新令牌**（fail-closed）：签发前必须能确认吊销状态，
     * 否则改密/重置密码刚做的吊销会被一张新令牌绕过。
     *
     * <p>用 503 而不是 400：400 会让前端把它显示成「用户名或密码错误」一类的凭据问题，
     * 用户只会反复重试；503 才是真实语义——凭据没问题，是认证依赖暂时不可用。
     * 网关侧敏感路径的降级响应用的也是 503，两端一致。
     */
    public long currentVersion(Long userId) {
        try {
            String value = redisTemplate.opsForValue().get(key(userId));
            if (!StringUtils.hasText(value)) {
                return 0L;
            }
            long version = Long.parseLong(value);
            if (version < 0) {
                throw new NumberFormatException("negative token version");
            }
            return version;
        } catch (DataAccessException e) {
            // 捕 DataAccessException 而不是 RedisConnectionFailureException：
            // 命令超时抛的是 QueryTimeoutException，两者只有共同父类。
            // 原先只捕连接失败，Redis 卡住（而非拒连）会漏成 500「系统繁忙」。
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE.value(), "认证状态暂不可用，请稍后再试");
        } catch (NumberFormatException e) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE.value(), "认证状态异常，请稍后再试");
        }
    }

    public void bumpVersion(Long userId) {
        try {
            redisTemplate.opsForValue().increment(key(userId));
            // 吊销所有 refresh token
            revokeAllRefreshTokens(userId);
        } catch (DataAccessException e) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE.value(), "认证状态刷新失败，请稍后重试");
        }
    }

    private void revokeAllRefreshTokens(Long userId) {
        try {
            sessionIndexService.revokeAllSessions(userId);
        } catch (RuntimeException exception) {
            // 版本提升已经使全部旧 access/refresh token 失效，索引补建或清理失败不撤销此保护。
            log.warn("令牌版本已提升，会话记录清理未完成: userId={}", userId, exception);
        }
    }

    private String key(Long userId) {
        if (userId == null) {
            throw new BusinessException("缺少用户身份");
        }
        return SecurityConstants.TOKEN_VERSION_KEY_PREFIX + userId;
    }

}
