package com.foodorder.common.security;

import com.foodorder.common.exception.BusinessException;

public final class RequestIdentity {
    /**
     * 管理员角色名。收口到这里而不是各控制器各自 {@code private static final}：
     * 原先 14 个文件各写一遍，改角色名要改 14 处，漏一处就是静默放行。
     */
    public static final String ROLE_ADMIN = "ADMIN";

    /**
     * 普通用户与商家角色名。与 {@link #ROLE_ADMIN} 同处一地的理由相同：这三个字符串是
     * 网关 JWT 过滤器写入 {@code X-Role}、各服务请求边界门禁、以及 ai-chat 助手工具可见性
     * 共用的同一份词汇，分散定义时改名只会漏改，而漏改的表现是静默放行或能力静默消失。
     *
     * <p>注意 marketing 的两个控制器仍各自持有 {@code ROLE_MERCHANT}/{@code ROLE_USER} 私有副本，
     * 属未收口的存量，替换它们会牵动鉴权分支，留待单独一次改动。
     */
    public static final String ROLE_USER = "USER";

    public static final String ROLE_MERCHANT = "MERCHANT";

    private RequestIdentity() {
    }

    public static Long requireUserId(Long userId) {
        if (userId == null) {
            throw new BusinessException(401, "用户未登录");
        }
        return userId;
    }

    /**
     * 管理端与内部管理助手接口的统一身份 + 角色门禁。
     *
     * <p><b>为什么要收口</b>：原先 18 处各自手写，而 {@code BusinessException(String)} 的默认
     * code 是 400，于是同一语义漂移出三种状态码——多数控制器「未登录/无权」都返回 400，
     * {@code AdminNotificationController} 甚至在同一个方法里未登录 401、无权 400。
     * 400 让调用方分不清「参数写错了」和「你没权限」；叠加 {@code CommonGlobalExceptionHandler}
     * 对 4xx 只打 {@code log.debug}，越权尝试在默认日志级别下等于零痕迹。
     *
     * <p>语义固定为：缺身份 401，角色不符 403，两者都不再落到 400。
     */
    public static void requireAdmin(Long userId, String role) {
        requireUserId(userId);
        if (!ROLE_ADMIN.equals(role)) {
            throw new BusinessException(403, "无权操作");
        }
    }
}
