package com.foodorder.aichat.assistant.tool.copilot;

import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.MerchantContextClient;
import com.foodorder.aichat.client.dto.AdminDashboardDTO;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Component
@ConditionalOnProperty(prefix = "ai.assistant", name = "admin-read-tools-enabled", havingValue = "true", matchIfMissing = true)
public class GetAdminPlatformOverviewTool implements AssistantTool<CopilotNoArgumentsRequest> {
    private static final BigDecimal HIGH_REFUND_RATE = new BigDecimal("10");
    private static final BigDecimal LOW_CONVERSION_RATE = new BigDecimal("50");

    private final MerchantContextClient merchantClient;

    public GetAdminPlatformOverviewTool(MerchantContextClient merchantClient) {
        this.merchantClient = merchantClient;
    }

    @Override
    public String name() {
        return "get_admin_platform_overview";
    }

    @Override
    public String description() {
        return "按当前管理员 RBAC 查询平台用户、商家、菜品、订单、销售和退款趋势，并生成未执行的运营策略草稿";
    }

    @Override
    public Class<CopilotNoArgumentsRequest> inputType() {
        return CopilotNoArgumentsRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.ADMIN_ROLE;
    }

    @Override
    public ActionResult execute(CopilotNoArgumentsRequest request, AssistantRequestContext context) {
        // 严格版：拿不到看板数据必须报故障。全零看板和「平台今天真的零单」在管理端无法区分，
        // 和 PaymentReconcileMetrics 宁可报 NaN 不报 0 是同一取舍（台账 R-4）。
        AdminDashboardDTO dashboard = CopilotToolSupport.requireData(
                () -> merchantClient.adminDashboard(context.userId(), context.role())
        );
        List<AdminDashboardDTO.DailySalesDTO> dailySales = dashboard.getDailySales() == null
                ? List.of() : dashboard.getDailySales();
        List<CopilotInsightResult.Item> trendItems = dailySales.stream()
                .map(day -> new CopilotInsightResult.Item(
                        day.getDate(),
                        day.getDate(),
                        CopilotToolSupport.money(day.getTotalAmount()) + " · "
                                + CopilotToolSupport.zero(day.getOrderCount()) + " 单",
                        "日趋势",
                        "/admin/home"
                ))
                .toList();

        CopilotInsightResult data = new CopilotInsightResult(
                name(),
                "平台运营概览",
                LocalDateTime.now(),
                List.of("管理员运营驾驶舱", "平台订单统计（近7日趋势）"),
                List.of(
                        new CopilotInsightResult.Metric("注册用户", String.valueOf(CopilotToolSupport.zero(dashboard.getUserCount())), "info"),
                        new CopilotInsightResult.Metric("活跃商家", String.valueOf(CopilotToolSupport.zero(dashboard.getActiveMerchantCount())), "info"),
                        new CopilotInsightResult.Metric("今日订单", String.valueOf(CopilotToolSupport.zero(dashboard.getTodayOrderCount())), "info"),
                        new CopilotInsightResult.Metric("今日销售额", CopilotToolSupport.money(dashboard.getTodaySalesAmount()), "success"),
                        new CopilotInsightResult.Metric("今日退款额", CopilotToolSupport.money(dashboard.getTodayRefundAmount()),
                                CopilotToolSupport.zero(dashboard.getTodayRefundAmount()).signum() > 0 ? "warning" : "success"),
                        new CopilotInsightResult.Metric("累计退款额", CopilotToolSupport.money(dashboard.getRefundAmount()),
                                CopilotToolSupport.zero(dashboard.getRefundAmount()).signum() > 0 ? "warning" : "success"),
                        new CopilotInsightResult.Metric("累计净销售额", CopilotToolSupport.money(dashboard.getNetSalesAmount()), "success"),
                        new CopilotInsightResult.Metric("支付成交率", CopilotToolSupport.percent(dashboard.getOrderConversionRate()), "info"),
                        new CopilotInsightResult.Metric("退款率", CopilotToolSupport.percent(dashboard.getRefundRate()),
                                CopilotToolSupport.zero(dashboard.getRefundRate()).compareTo(HIGH_REFUND_RATE) >= 0 ? "danger" : "success")
                ),
                trendItems,
                List.of(new CopilotInsightResult.Draft(
                        "platform-strategy",
                        "运营策略草稿",
                        strategyDraft(dashboard)
                )),
                new CopilotInsightResult.Navigation("打开运营驾驶舱", "/admin/home"),
                "支付成交率按订单中的已支付比例计算，不代表访问转化率；统计和建议均为只读结果；"
                        + "不会审核商家、创建活动、发券、封禁账号或修改财务数据。"
        );
        return ActionResult.success(name(), data, List.of());
    }

    private String strategyDraft(AdminDashboardDTO dashboard) {
        BigDecimal refundRate = CopilotToolSupport.zero(dashboard.getRefundRate());
        BigDecimal conversionRate = CopilotToolSupport.zero(dashboard.getOrderConversionRate());
        if (refundRate.compareTo(HIGH_REFUND_RATE) >= 0) {
            return "建议优先按商家和履约阶段复核退款率波动，核验退款原因及资金状态后再制定治理措施。本草稿未执行审核、处罚或财务操作。";
        }
        if (conversionRate.compareTo(LOW_CONVERSION_RATE) < 0) {
            return "建议分渠道核对下单转化漏斗，并抽样检查商家营业状态、菜品可售性和优惠规则。本草稿未创建活动或发放优惠券。";
        }
        return "当前核心指标相对稳定，建议继续监控近7日订单、销售和退款趋势，并对异常波动进行人工复核。本草稿未执行任何管理操作。";
    }
}
