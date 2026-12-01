package com.foodorder.authuser.service;

import java.util.Map;

public interface RefreshTokenService {
    /**
     * 生成 refresh token 并存储到 Redis
     *
     * @param userId      用户ID
     * @param sessionId   会话ID
     * @param deviceInfo  设备信息
     * @param ip          客户端IP
     * @return 高熵随机 refresh token（仅返回给客户端，Redis 保存其摘要）
     */
    String generateRefreshToken(Long userId, String sessionId, Map<String, Object> deviceInfo, String ip);

    /**
     * 验证并轮换 refresh token，同时刷新 access token
     *
     * @param refreshToken refresh token
     * @return 包含新 access token 的 Map，如果验证失败返回 null
     */
    Map<String, Object> validateAndRefresh(String refreshToken);

    /**
     * 吊销单个 refresh token（单设备登出）
     *
     * @param refreshToken refresh token
     */
    void revokeRefreshToken(String refreshToken);

    /**
     * 吊销用户所有 refresh token（全部登出）
     *
     * @param userId 用户ID
     */
    void revokeAllRefreshTokens(Long userId);
}
