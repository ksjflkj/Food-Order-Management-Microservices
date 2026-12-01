package com.foodorder.aichat.assistant.tool.copilot;

import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.ProductContextClient;
import com.foodorder.aichat.client.dto.MerchantCatalogHealthDTO;
import com.foodorder.common.exception.BusinessException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Component
@ConditionalOnProperty(prefix = "ai.assistant", name = "merchant-read-tools-enabled", havingValue = "true", matchIfMissing = true)
public class GetMerchantCatalogHealthTool implements AssistantTool<MerchantCatalogHealthRequest> {
    private final ProductContextClient productClient;

    public GetMerchantCatalogHealthTool(ProductContextClient productClient) {
        this.productClient = productClient;
    }

    @Override
    public String name() { return "get_merchant_catalog_health"; }

    @Override
    public String description() {
        return "检查本人有效门店的菜品目录健康度，包括缺货、低库存、下架、缺图和未分类；简单菜品没有SKU是合法模型，本工具只读";
    }

    @Override
    public Class<MerchantCatalogHealthRequest> inputType() { return MerchantCatalogHealthRequest.class; }

    @Override
    public Set<String> allowedRoles() { return AssistantRoles.MERCHANT_ROLE; }

    @Override
    public ActionResult execute(MerchantCatalogHealthRequest request, AssistantRequestContext context) {
        Long merchantId = CopilotToolSupport.scopeMerchantId(request == null ? null : request.getMerchantId(), context);
        String issue = request == null || request.getIssue() == null ? null : request.getIssue().name();
        int limit = request == null || request.getLimit() == null ? 10 : request.getLimit();
        MerchantCatalogHealthDTO health = CopilotToolSupport.requireData(
                () -> productClient.merchantCatalogHealth(context.userId(), merchantId, issue, limit)
        );
        if (health == null) {
            throw new BusinessException(503, "菜品目录健康度暂时不可用");
        }
        List<MerchantCatalogHealthDTO.Issue> attention = health.items() == null ? List.of() : health.items();
        List<CopilotInsightResult.Item> items = attention.stream()
                .filter(item -> item != null && item.dishId() != null)
                .limit(limit)
                .map(this::toItem)
                .toList();
        CopilotInsightResult data = new CopilotInsightResult(
                name(), "菜品目录健康度", LocalDateTime.now(),
                List.of("服务端本人门店归属", "商家菜品目录全量聚合"),
                List.of(
                        new CopilotInsightResult.Metric("菜品总数", String.valueOf(health.total()), "info"),
                        new CopilotInsightResult.Metric("在售", String.valueOf(health.onSale()), "success"),
                        new CopilotInsightResult.Metric("缺货", String.valueOf(health.outOfStock()), health.outOfStock() == 0 ? "success" : "danger"),
                        new CopilotInsightResult.Metric("低库存", String.valueOf(health.lowStock()), health.lowStock() == 0 ? "success" : "warning"),
                        new CopilotInsightResult.Metric("下架", String.valueOf(health.offSale()), health.offSale() == 0 ? "success" : "warning"),
                        new CopilotInsightResult.Metric("资料不完整", String.valueOf(health.missingImage() + health.uncategorized()), health.missingImage() + health.uncategorized() == 0 ? "success" : "warning")
                ),
                items, List.of(),
                new CopilotInsightResult.Navigation("打开菜品管理", "/merchant/dish"),
                "低库存固定为在售且库存1-10，库存-1表示不限库存；简单菜品无SKU不会被误报。本工具不会修改菜品或库存。"
        );
        return ActionResult.success(name(), data, List.of());
    }

    private CopilotInsightResult.Item toItem(MerchantCatalogHealthDTO.Issue item) {
        List<String> issues = item.issues() == null ? List.of() : item.issues();
        String badge = issues.isEmpty() ? "待检查" : issueLabel(issues.get(0));
        String stock = item.stock() == null || item.stock() < 0 ? "不限库存" : "库存 " + item.stock();
        String issueSummary = issues.stream().map(this::issueLabel).distinct().reduce((left, right) -> left + "、" + right).orElse("待检查");
        return new CopilotInsightResult.Item(
                String.valueOf(item.dishId()),
                CopilotToolSupport.safeText(item.dishName()),
                stock + " · " + issueSummary,
                badge,
                "/merchant/dish"
        );
    }

    private String issueLabel(String issue) {
        if (issue == null) return "待检查";
        return switch (issue) {
            case "OUT_OF_STOCK" -> "缺货";
            case "LOW_STOCK" -> "低库存";
            case "OFF_SALE" -> "已下架";
            case "MISSING_IMAGE" -> "缺少图片";
            case "UNCATEGORIZED" -> "未分类";
            default -> "待检查";
        };
    }
}
