package com.foodorder.authuser.service;

import com.foodorder.authuser.vo.LoginHistoryVO;
import org.springframework.data.domain.Page;

public interface AuthAuditService {
    /**
     * 记录登录审计日志
     *
     * @param userId    用户ID（登录失败时可能为null）
     * @param account   登录账号（手机号已脱敏）
     * @param ip        客户端IP
     * @param userAgent User-Agent
     * @param success   是否成功
     * @param reason    失败原因（成功时可为null）
     * @param sessionId 会话ID（成功时必填）
     */
    void logLogin(Long userId, String account, String ip, String userAgent,
                  boolean success, String reason, String sessionId);

    /**
     * 记录注册审计日志
     */
    void logRegister(Long userId, String ip, String userAgent);

    /**
     * 记录登出审计日志
     *
     * @param logoutAll 是否为全部登出
     */
    void logLogout(Long userId, String ip, String userAgent, String sessionId, boolean logoutAll);

    /**
     * 记录修改密码审计日志
     */
    void logPasswordChange(Long userId, String ip, String userAgent);

    /**
     * 记录重置密码审计日志
     */
    void logPasswordReset(Long userId, String ip, String userAgent);

    /**
     * 记录刷新Token审计日志
     */
    void logRefreshToken(Long userId, String ip, String userAgent, String sessionId);

    /**
     * 查询登录历史
     */
    Page<LoginHistoryVO> queryLoginHistory(Long userId, int page, int size);
}
