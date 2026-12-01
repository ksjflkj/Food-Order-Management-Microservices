package com.foodorder.aichat.assistant.tool;

import com.foodorder.common.security.RequestIdentity;

import java.util.Set;

/**
 * 助手工具的 {@code allowedRoles()} 取值。
 *
 * <p><b>为什么收口</b>：这四个集合原先在 5 个 {@code XxxToolSupport} 里被定义了 8 遍
 * （{@code USER_ROLE} 三份、{@code PUBLIC_ROLES} 两份，另加 merchant/admin 各一份），
 * cart 的三个工具还直接内联 {@code Set.of("USER")}。同一个语义有 8 个定义点，
 * 加一个角色或改一个角色名就得逐包找齐，漏掉一处的表现不是报错而是某个工具对某类用户
 * 静默消失（或静默出现）——{@code ToolRegistry} 只按集合是否包含当前角色过滤，不会校验取值合法。
 *
 * <p>角色名本身取自 {@link RequestIdentity}，与请求边界门禁共用同一份字符串：工具可见性和
 * {@code requireAdmin} 判定的必须是同一个 "ADMIN"，否则改名时两边会漂移。
 */
public final class AssistantRoles {
    /** 仅登录用户：下单、退款、购物车、个人数据读取。 */
    public static final Set<String> USER_ROLE = Set.of(RequestIdentity.ROLE_USER);

    /** 仅商家：merchant copilot 工具族。 */
    public static final Set<String> MERCHANT_ROLE = Set.of(RequestIdentity.ROLE_MERCHANT);

    /** 仅管理员：admin copilot 工具族。 */
    public static final Set<String> ADMIN_ROLE = Set.of(RequestIdentity.ROLE_ADMIN);

    /**
     * 三个角色都可见：菜品/商家检索、活动、公开评价等浏览类工具。
     *
     * <p>刻意不与 {@code AssistantOrchestrator.SUPPORTED_ROLES} 合并——那个集合是「谁能用助手」
     * 的 403 门禁，这个是「这个工具对谁可见」。当前取值相同纯属巧合，合并后新增一个能用助手的
     * 角色会顺带让它看到全部浏览类工具。
     */
    public static final Set<String> PUBLIC_ROLES = Set.of(
            RequestIdentity.ROLE_USER,
            RequestIdentity.ROLE_MERCHANT,
            RequestIdentity.ROLE_ADMIN
    );

    private AssistantRoles() {
    }
}
