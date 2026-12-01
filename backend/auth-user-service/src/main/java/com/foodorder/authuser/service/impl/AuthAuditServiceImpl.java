package com.foodorder.authuser.service.impl;

import com.foodorder.authuser.entity.AuthAuditLog;
import com.foodorder.authuser.mapper.AuthAuditLogMapper;
import com.foodorder.authuser.service.AuthAuditService;
import com.foodorder.authuser.vo.LoginHistoryVO;
import com.foodorder.common.web.PageSupport;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

@Service
@Slf4j
public class AuthAuditServiceImpl implements AuthAuditService {
    private final AuthAuditLogMapper auditLogMapper;

    public AuthAuditServiceImpl(AuthAuditLogMapper auditLogMapper) {
        this.auditLogMapper = auditLogMapper;
    }

    @Override
    public void logLogin(Long userId, String account, String ip, String userAgent,
                         boolean success, String reason, String sessionId) {
        AuthAuditLog auditLog = new AuthAuditLog();
        auditLog.setUserId(userId);
        auditLog.setAction(success ? "LOGIN" : "LOGIN_FAILED");
        auditLog.setAccount(account);
        auditLog.setIp(ip);
        auditLog.setUserAgent(userAgent);
        auditLog.setResult(success ? "SUCCESS" : "FAILED");
        auditLog.setReason(reason);
        auditLog.setSessionId(sessionId);

        try {
            auditLogMapper.insert(auditLog);
        } catch (Exception ex) {
            // 审计日志写入失败不影响主流程，记录错误后继续
            log.error("审计日志写入失败: action={}, userId={}, ip={}", auditLog.getAction(), userId, ip, ex);
        }
    }

    @Override
    public void logRegister(Long userId, String ip, String userAgent) {
        AuthAuditLog auditLog = new AuthAuditLog();
        auditLog.setUserId(userId);
        auditLog.setAction("REGISTER");
        auditLog.setIp(ip);
        auditLog.setUserAgent(userAgent);
        auditLog.setResult("SUCCESS");

        try {
            auditLogMapper.insert(auditLog);
        } catch (Exception ex) {
            log.error("审计日志写入失败: action=REGISTER, userId={}, ip={}", userId, ip, ex);
        }
    }

    @Override
    public void logLogout(Long userId, String ip, String userAgent, String sessionId, boolean logoutAll) {
        AuthAuditLog auditLog = new AuthAuditLog();
        auditLog.setUserId(userId);
        auditLog.setAction(logoutAll ? "LOGOUT_ALL" : "LOGOUT");
        auditLog.setIp(ip);
        auditLog.setUserAgent(userAgent);
        auditLog.setResult("SUCCESS");
        auditLog.setSessionId(sessionId);

        try {
            auditLogMapper.insert(auditLog);
        } catch (Exception ex) {
            log.error("审计日志写入失败: action={}, userId={}, ip={}", auditLog.getAction(), userId, ip, ex);
        }
    }

    @Override
    public void logPasswordChange(Long userId, String ip, String userAgent) {
        AuthAuditLog auditLog = new AuthAuditLog();
        auditLog.setUserId(userId);
        auditLog.setAction("PASSWORD_CHANGE");
        auditLog.setIp(ip);
        auditLog.setUserAgent(userAgent);
        auditLog.setResult("SUCCESS");

        try {
            auditLogMapper.insert(auditLog);
        } catch (Exception ex) {
            log.error("审计日志写入失败: action=PASSWORD_CHANGE, userId={}, ip={}", userId, ip, ex);
        }
    }

    @Override
    public void logPasswordReset(Long userId, String ip, String userAgent) {
        AuthAuditLog auditLog = new AuthAuditLog();
        auditLog.setUserId(userId);
        auditLog.setAction("PASSWORD_RESET");
        auditLog.setIp(ip);
        auditLog.setUserAgent(userAgent);
        auditLog.setResult("SUCCESS");

        try {
            auditLogMapper.insert(auditLog);
        } catch (Exception ex) {
            log.error("审计日志写入失败: action=PASSWORD_RESET, userId={}, ip={}", userId, ip, ex);
        }
    }

    @Override
    public void logRefreshToken(Long userId, String ip, String userAgent, String sessionId) {
        AuthAuditLog auditLog = new AuthAuditLog();
        auditLog.setUserId(userId);
        auditLog.setAction("REFRESH_TOKEN");
        auditLog.setIp(ip);
        auditLog.setUserAgent(userAgent);
        auditLog.setResult("SUCCESS");
        auditLog.setSessionId(sessionId);

        try {
            auditLogMapper.insert(auditLog);
        } catch (Exception ex) {
            log.error("审计日志写入失败: action=REFRESH_TOKEN, userId={}, ip={}", userId, ip, ex);
        }
    }

    @Override
    public Page<LoginHistoryVO> queryLoginHistory(Long userId, int page, int size) {
        int normalizedPage = (int) PageSupport.current(page);
        int normalizedSize = (int) PageSupport.size(size);
        long offsetValue = (long) (normalizedPage - 1) * normalizedSize;
        int offset = offsetValue > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) offsetValue;
        List<AuthAuditLog> logs = auditLogMapper.selectLoginHistory(userId, offset, normalizedSize);
        long total = auditLogMapper.countByUserId(userId);

        List<LoginHistoryVO> vos = logs.stream()
                .map(this::toVO)
                .collect(Collectors.toList());

        return new PageImpl<>(vos, PageRequest.of(normalizedPage - 1, normalizedSize), total);
    }

    private LoginHistoryVO toVO(AuthAuditLog log) {
        LoginHistoryVO vo = new LoginHistoryVO();
        vo.setId(log.getId());
        vo.setAction(log.getAction());
        vo.setAccount(log.getAccount());
        vo.setIp(log.getIp());
        vo.setUserAgent(log.getUserAgent());
        vo.setResult(log.getResult());
        vo.setReason(log.getReason());
        vo.setSessionId(log.getSessionId());
        vo.setCreateTime(log.getCreateTime());
        return vo;
    }
}
