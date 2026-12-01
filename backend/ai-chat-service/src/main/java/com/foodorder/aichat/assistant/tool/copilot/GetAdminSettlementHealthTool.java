package com.foodorder.aichat.assistant.tool.copilot;

import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.AdminMerchantAssistantClient;
import com.foodorder.aichat.client.dto.AdminAssistantSettlementHealthDTO;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Component
@ConditionalOnProperty(prefix = "ai.assistant", name = "admin-read-tools-enabled", havingValue = "true", matchIfMissing = true)
public class GetAdminSettlementHealthTool implements AssistantTool<AdminSettlementHealthRequest> {
    private final AdminMerchantAssistantClient client;

    public GetAdminSettlementHealthTool(AdminMerchantAssistantClient client) { this.client = client; }
    @Override public String name() { return "get_admin_settlement_health"; }
    @Override public String description() { return "查询平台结算余额、提现积压和今日退款结算摘要，只读且不审批或付款"; }
    @Override public Class<AdminSettlementHealthRequest> inputType() { return AdminSettlementHealthRequest.class; }
    @Override public Set<String> allowedRoles() { return AssistantRoles.ADMIN_ROLE; }

    @Override
    public ActionResult execute(AdminSettlementHealthRequest request, AssistantRequestContext context) {
        int limit = request == null || request.getRecentLimit() == null ? 5 : request.getRecentLimit();
        AdminAssistantSettlementHealthDTO data = CopilotToolSupport.requireData(
                () -> client.settlementHealth(context.userId(), context.role(), limit));
        CopilotInsightResult result = new CopilotInsightResult(
                name(), "平台结算健康", data.queriedAt() == null ? LocalDateTime.now() : data.queriedAt(),
                List.of("平台账户聚合", "提现状态聚合", "近期脱敏资金记录"),
                WithdrawalInsightSupport.append(List.of(
                        new CopilotInsightResult.Metric("可用余额", CopilotToolSupport.money(data.totalAvailableBalance()), "success"),
                        new CopilotInsightResult.Metric("提现冻结", CopilotToolSupport.money(data.totalPendingBalance()), "info"),
                        new CopilotInsightResult.Metric("累计结算", CopilotToolSupport.money(data.totalSettledAmount()), "success"),
                        new CopilotInsightResult.Metric("累计已提现记账", CopilotToolSupport.money(data.totalWithdrawnAmount()), "info"),
                        new CopilotInsightResult.Metric("待审提现", data.pendingWithdrawCount() + " 笔 · " + CopilotToolSupport.money(data.pendingWithdrawAmount()),
                                data.pendingWithdrawCount() == 0 ? "success" : "warning"),
                        new CopilotInsightResult.Metric("已通过提现", data.approvedWithdrawCount() + " 笔 · " + CopilotToolSupport.money(data.approvedWithdrawAmount()),
                                "info"),
                        new CopilotInsightResult.Metric("已驳回提现", data.rejectedWithdrawCount() + " 笔", "info"),
                        new CopilotInsightResult.Metric("今日结算", CopilotToolSupport.money(data.todaySettlementAmount()), "info"),
                        new CopilotInsightResult.Metric("今日退款", CopilotToolSupport.money(data.todayRefundAmount()),
                                CopilotToolSupport.zero(data.todayRefundAmount()).signum() == 0 ? "success" : "warning")
                ),data.withdrawalOverview()),
                data.recentRecords().stream().filter(record -> record != null && record.id() != null)
                        .map(record -> new CopilotInsightResult.Item(
                                String.valueOf(record.id()), CopilotToolSupport.safeText(record.merchantName()),
                                CopilotToolSupport.money(record.amount()) + " · " + CopilotToolSupport.time(record.createdAt()),
                                CopilotToolSupport.safeText(record.type()), "/admin/settlement"
                        )).toList(),
                List.of(),
                new CopilotInsightResult.Navigation("打开平台结算", "/admin/settlement"),
                WithdrawalInsightSupport.BOUNDARY
        );
        return ActionResult.success(name(), result, List.of());
    }
}
