package com.foodorder.file.service;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.file.config.FileStorageProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.scripting.support.ResourceScriptSource;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;

@Service
public class UploadQuotaLimiter {
    private static final long ALLOWED = 1L;
    private static final long RATE_LIMITED = -1L;
    private static final long QUOTA_EXCEEDED = -2L;

    private final StringRedisTemplate redisTemplate;
    private final int requestLimit;
    private final Duration rateWindow;
    private final long userQuotaBytes;
    private final RedisScript<Long> reserveScript;
    private final RedisScript<Long> releaseScript;
    private final RedisScript<Long> evidenceReserveScript;
    private final RedisScript<Long> evidenceRetireScript;

    public UploadQuotaLimiter(StringRedisTemplate redisTemplate, FileStorageProperties properties) {
        this.redisTemplate = redisTemplate;
        this.requestLimit = properties.getRequestLimit();
        this.rateWindow = properties.getRateWindow();
        this.userQuotaBytes = properties.getUserQuotaBytes();
        if (requestLimit <= 0 || rateWindow == null || rateWindow.isZero() || rateWindow.isNegative()
                || userQuotaBytes <= 0) {
            throw new IllegalStateException("上传频控与配额配置必须为正数");
        }
        this.reserveScript = loadScript("lua/upload-reserve.lua");
        this.releaseScript = loadScript("lua/upload-release.lua");
        this.evidenceReserveScript = loadScript("lua/evidence-reserve.lua");
        this.evidenceRetireScript = loadScript("lua/evidence-retire.lua");
    }

    public void reserve(Long userId, long bytes) {
        requireIdentityAndBytes(userId, bytes);
        Long result;
        try {
            result = redisTemplate.execute(
                    reserveScript,
                    List.of(rateKey(userId), quotaKey(userId)),
                    String.valueOf(requestLimit),
                    String.valueOf(rateWindow.toMillis()),
                    String.valueOf(bytes),
                    String.valueOf(userQuotaBytes));
        } catch (DataAccessException e) {
            throw unavailable();
        }
        if (Long.valueOf(ALLOWED).equals(result)) {
            return;
        }
        if (Long.valueOf(RATE_LIMITED).equals(result)) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS.value(), "上传请求过于频繁，请稍后再试");
        }
        if (Long.valueOf(QUOTA_EXCEEDED).equals(result)) {
            throw new BusinessException(HttpStatus.PAYLOAD_TOO_LARGE.value(), "用户存储配额已用尽");
        }
        throw unavailable();
    }

    public void release(Long userId, long bytes) {
        requireIdentityAndBytes(userId, bytes);
        try {
            Long result = redisTemplate.execute(
                    releaseScript,
                    List.of(quotaKey(userId)),
                    String.valueOf(bytes));
            if (result == null || result < 0L) {
                throw unavailable();
            }
        } catch (DataAccessException e) {
            throw unavailable();
        }
    }

    public void reserveEvidence(Long userId,String storageKey,long bytes) {
        requireIdentityAndBytes(userId,bytes);
        try {
            Long result=redisTemplate.execute(evidenceReserveScript,List.of(rateKey(userId),quotaKey(userId),evidenceKey(userId,storageKey)),
                    String.valueOf(requestLimit),String.valueOf(rateWindow.toMillis()),String.valueOf(bytes),String.valueOf(userQuotaBytes));
            if (Long.valueOf(1).equals(result)) return;
            if (Long.valueOf(-1).equals(result)) throw new BusinessException(429,"上传请求过于频繁，请稍后再试");
            if (Long.valueOf(-2).equals(result)) throw new BusinessException(413,"用户存储配额已用尽");
            if (Long.valueOf(-3).equals(result) || Long.valueOf(-4).equals(result)) throw new BusinessException(409,"凭证预留已变化或撤销");
            throw unavailable();
        } catch (DataAccessException ex) { throw unavailable(); }
    }
    public void retireEvidence(Long userId,String storageKey) {
        requireIdentityAndBytes(userId,0);
        try {
            Long result=redisTemplate.execute(evidenceRetireScript,List.of(quotaKey(userId),evidenceKey(userId,storageKey)));
            if (result==null || result<0) throw unavailable();
        } catch (DataAccessException ex) { throw unavailable(); }
    }
    private String evidenceKey(Long userId,String storageKey) {
        if (storageKey==null || !storageKey.matches("[a-f0-9]{32}\\.bin")) throw new BusinessException(409,"凭证存储标识无效");
        return "file:upload:{"+userId+"}:evidence:"+storageKey;
    }

    private void requireIdentityAndBytes(Long userId, long bytes) {
        if (userId == null || userId <= 0) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED.value(), "缺少用户身份");
        }
        if (bytes < 0) {
            throw new BusinessException("文件大小不合法");
        }
    }

    private String rateKey(Long userId) {
        return "file:upload:{" + userId + "}:rate";
    }

    private String quotaKey(Long userId) {
        return "file:upload:{" + userId + "}:quota";
    }

    private BusinessException unavailable() {
        return new BusinessException(HttpStatus.SERVICE_UNAVAILABLE.value(), "上传服务暂不可用，请稍后重试");
    }

    private static RedisScript<Long> loadScript(String path) {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setScriptSource(new ResourceScriptSource(new ClassPathResource(path)));
        script.setResultType(Long.class);
        return script;
    }
}
