package com.foodorder.aichat.assistant.tool.copilot;

import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.MerchantContextClient;
import com.foodorder.aichat.client.dto.MerchantAssistantSettlementSummaryDTO;
import com.foodorder.common.exception.BusinessException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Component
@ConditionalOnProperty(prefix = "ai.assistant", name = "merchant-read-tools-enabled", havingValue = "true", matchIfMissing = true)
public class GetMerchantSettlementSummaryTool implements AssistantTool<MerchantSettlementSummaryRequest> {
    private final MerchantContextClient merchantClient;

    public GetMerchantSettlementSummaryTool(MerchantContextClient merchantClient) {
        this.merchantClient = merchantClient;
    }

    @Override
    public String name() { return "get_merchant_settlement_summary"; }

    @Override
    public String description() {
        return "查询当前商家账号本人有效门店的结算余额、7/30/90天资金汇总和有限条近期流水；只读，不返回收款账号且不会申请提现";
    }

    @Override
    public Class<MerchantSettlementSummaryRequest> inputType() { return MerchantSettlementSummaryRequest.class; }

    @Override
    public Set<String> allowedRoles() { return AssistantRoles.MERCHANT_ROLE; }

    @Override
    public ActionResult execute(MerchantSettlementSummaryRequest request, AssistantRequestContext context) {
        int days = request == null || request.getDays() == null ? 30 : request.getDays();
        if (days != 7 && days != 30 && days != 90) {
            throw new BusinessException(400, "结算统计周期只支持7天、30天或90天");
        }
        int recentLimit = request == null || request.getRecentLimit() == null ? 5 : request.getRecentLimit();
        Long merchantId = CopilotToolSupport.scopeMerchantId(request == null ? null : request.getMerchantId(), context);
        MerchantAssistantSettlementSummaryDTO summary = CopilotToolSupport.requireData(
                () -> merchantClient.assistantSettlementSummary(context.userId(), merchantId, days, recentLimit)
        );
        if (summary == null) {
            throw new BusinessException(503, "结算摘要暂时不可用");
        }
        List<MerchantAssistantSettlementSummaryDTO.Record> records = summary.recentRecords() == null
                ? List.of() : summary.recentRecords();
        List<CopilotInsightResult.Item> items = records.stream()
                .filter(record -> record != null && record.id() != null)
                .limit(recentLimit)
                .map(this::toItem)
                .toList();
        long pendingWithdrawCount = CopilotToolSupport.zero(summary.pendingWithdrawCount());
        LocalDateTime queriedAt = summary.queriedAt() == null ? LocalDateTime.now() : summary.queriedAt();
        CopilotInsightResult data = new CopilotInsightResult(
                name(), "资金结算摘要", queriedAt,
                List.of("服务端本人门店归属", "商家账户与结算流水"),
                WithdrawalInsightSupport.append(List.of(
                        new CopilotInsightResult.Metric("可用余额", CopilotToolSupport.money(summary.availableBalance()), "success"),
                        new CopilotInsightResult.Metric("待结算", CopilotToolSupport.money(summary.pendingSettlementBalance()), "info"),
                        new CopilotInsightResult.Metric("售后冻结", CopilotToolSupport.money(summary.afterSaleFrozenAmount()), "warning"),
                        new CopilotInsightResult.Metric("提现冻结", CopilotToolSupport.money(summary.pendingBalance()), "info"),
                        new CopilotInsightResult.Metric("待追偿", CopilotToolSupport.money(summary.receivableAmount()), "warning"),
                        new CopilotInsightResult.Metric(days + "天结算", CopilotToolSupport.money(summary.periodSettlementAmount()), "success"),
                        new CopilotInsightResult.Metric(days + "天退款冲回", CopilotToolSupport.money(summary.periodRefundAmount()), CopilotToolSupport.zero(summary.periodRefundAmount()).signum() == 0 ? "success" : "warning"),
                        new CopilotInsightResult.Metric("待审核提现", pendingWithdrawCount + " 笔 · " + CopilotToolSupport.money(summary.pendingWithdrawAmount()), pendingWithdrawCount == 0 ? "success" : "warning"),
                        new CopilotInsightResult.Metric("统计门店", String.valueOf(CopilotToolSupport.zero(summary.merchantCount())), "info")
                ),summary.withdrawalOverview()),
                items, List.of(),
                new CopilotInsightResult.Navigation("打开资金结算", "/merchant/settlement"),
                "仅展示本人有效门店的只读摘要，不返回收款账号或内部请求号。"+WithdrawalInsightSupport.BOUNDARY
        );
        return ActionResult.success(name(), data, List.of());
    }

    private CopilotInsightResult.Item toItem(MerchantAssistantSettlementSummaryDTO.Record record) {
        return new CopilotInsightResult.Item(
                String.valueOf(record.id()),
                CopilotToolSupport.safeText(record.merchantName()),
                CopilotToolSupport.money(record.amount()) + " · " + CopilotToolSupport.time(record.createTime()),
                settlementType(record.type()),
                "/merchant/settlement"
        );
    }

    private String settlementType(String type) {
        if (type == null) return "资金记录";
        return switch (type) {
            case "SETTLEMENT", "INCOME", "ORDER_SETTLE" -> "订单结算";
            case "REFUND", "REFUND_REVERSAL", "ORDER_REFUND" -> "退款冲回";
            case "WITHDRAW_APPLY" -> "提现申请占用";
            case "WITHDRAW_SUCCESS" -> "已提现记账";
            case "WITHDRAW_REJECT", "WITHDRAW_FAILED", "WITHDRAW_CANCELLED" -> "提现释放记账";
            case "WITHDRAW_RECLASSIFY" -> "历史未付款重分类";
            case "WITHDRAW" -> "提现";
            default -> "资金记录";
        };
    }
}
