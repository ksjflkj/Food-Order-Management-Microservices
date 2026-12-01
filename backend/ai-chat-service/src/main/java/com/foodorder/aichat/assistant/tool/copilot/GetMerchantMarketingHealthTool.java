package com.foodorder.aichat.assistant.tool.copilot;

import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.MarketingContextClient;
import com.foodorder.aichat.client.dto.MerchantMarketingHealthDTO;
import com.foodorder.common.exception.BusinessException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Component
@ConditionalOnProperty(prefix = "ai.assistant", name = "merchant-read-tools-enabled", havingValue = "true", matchIfMissing = true)
public class GetMerchantMarketingHealthTool implements AssistantTool<MerchantMarketingHealthRequest> {
    private final MarketingContextClient marketingClient;

    public GetMerchantMarketingHealthTool(MarketingContextClient marketingClient) {
        this.marketingClient = marketingClient;
    }

    @Override
    public String name() { return "get_merchant_marketing_health"; }

    @Override
    public String description() {
        return "查询本人有效门店优惠券和满减活动的运行健康度，包括待开始、7天内到期、已结束、停用和优惠券领完；只读且不评价营销效果";
    }

    @Override
    public Class<MerchantMarketingHealthRequest> inputType() { return MerchantMarketingHealthRequest.class; }

    @Override
    public Set<String> allowedRoles() { return AssistantRoles.MERCHANT_ROLE; }

    @Override
    public ActionResult execute(MerchantMarketingHealthRequest request, AssistantRequestContext context) {
        Long merchantId = CopilotToolSupport.scopeMerchantId(request == null ? null : request.getMerchantId(), context);
        String issue = request == null || request.getIssue() == null ? null : request.getIssue().name();
        int limit = request == null || request.getLimit() == null ? 10 : request.getLimit();
        MerchantMarketingHealthDTO health = CopilotToolSupport.requireData(
                () -> marketingClient.merchantMarketingHealth(context.userId(), merchantId, issue, limit)
        );
        if (health == null) {
            throw new BusinessException(503, "营销健康度暂时不可用");
        }
        List<MerchantMarketingHealthDTO.Item> attention = health.items() == null ? List.of() : health.items();
        List<CopilotInsightResult.Item> items = attention.stream()
                .filter(item -> item != null && item.id() != null)
                .limit(limit)
                .map(this::toItem)
                .toList();
        CopilotInsightResult data = new CopilotInsightResult(
                name(), "营销活动健康度", LocalDateTime.now(),
                List.of("服务端本人门店归属", "本人优惠券与满减活动"),
                List.of(
                        new CopilotInsightResult.Metric("生效中", String.valueOf(health.running()), "success"),
                        new CopilotInsightResult.Metric("待开始", String.valueOf(health.scheduled()), "info"),
                        new CopilotInsightResult.Metric("7天内到期", String.valueOf(health.expiringSoon()), health.expiringSoon() == 0 ? "success" : "warning"),
                        new CopilotInsightResult.Metric("优惠券已领完", String.valueOf(health.exhausted()), health.exhausted() == 0 ? "success" : "warning"),
                        new CopilotInsightResult.Metric("已结束", String.valueOf(health.ended()), "info"),
                        new CopilotInsightResult.Metric("已停用", String.valueOf(health.disabled()), "info")
                ),
                items, List.of(),
                new CopilotInsightResult.Navigation("打开营销管理", "/merchant/marketing"),
                "仅展示本人门店的配置和运行状态；当前没有核销归因数据，不将领取数量描述为营销效果，也不会创建或修改活动。"
        );
        return ActionResult.success(name(), data, List.of());
    }

    private CopilotInsightResult.Item toItem(MerchantMarketingHealthDTO.Item item) {
        String type = "COUPON".equals(item.type()) ? "优惠券" : "满减活动";
        String period = CopilotToolSupport.time(item.startTime()) + " 至 " + CopilotToolSupport.time(item.endTime());
        String remain = item.remainCount() == null ? "" : " · 剩余 " + item.remainCount();
        return new CopilotInsightResult.Item(
                type + "-" + item.id(),
                CopilotToolSupport.safeText(item.name()),
                period + remain,
                marketingBadge(item),
                "/merchant/marketing"
        );
    }

    private String marketingBadge(MerchantMarketingHealthDTO.Item item) {
        if (item.exhausted()) return "已领完";
        if (item.expiringSoon()) return "即将到期";
        if (item.runtimeStatus() == null) return "未知状态";
        return switch (item.runtimeStatus()) {
            case "RUNNING" -> "生效中";
            case "SCHEDULED", "NOT_STARTED" -> "待开始";
            case "ENDED" -> "已结束";
            case "DISABLED" -> "已停用";
            default -> "未知状态";
        };
    }
}
