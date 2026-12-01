package com.foodorder.aichat.assistant.tool.copilot;

import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.MerchantContextClient;
import com.foodorder.aichat.client.dto.MerchantAssistantStoreDTO;
import com.foodorder.common.exception.BusinessException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Component
@ConditionalOnProperty(prefix = "ai.assistant", name = "merchant-read-tools-enabled", havingValue = "true", matchIfMissing = true)
public class GetMerchantShopStatusTool implements AssistantTool<MerchantShopStatusRequest> {
    private final MerchantContextClient merchantClient;

    public GetMerchantShopStatusTool(MerchantContextClient merchantClient) {
        this.merchantClient = merchantClient;
    }

    @Override
    public String name() { return "get_merchant_shop_status"; }

    @Override
    public String description() {
        return "查询当前商家账号本人门店的审核和营业状态；可限定本人门店ID，只读且不会开店、打烊或修改资料";
    }

    @Override
    public Class<MerchantShopStatusRequest> inputType() { return MerchantShopStatusRequest.class; }

    @Override
    public Set<String> allowedRoles() { return AssistantRoles.MERCHANT_ROLE; }

    @Override
    public ActionResult execute(MerchantShopStatusRequest request, AssistantRequestContext context) {
        Long merchantId = CopilotToolSupport.scopeMerchantId(request == null ? null : request.getMerchantId(), context);
        List<MerchantAssistantStoreDTO> stores = CopilotToolSupport.requireData(
                () -> merchantClient.assistantStores(context.userId())
        );
        stores = stores == null ? List.of() : stores.stream().filter(store -> store != null && store.merchantId() != null).toList();
        if (merchantId != null) {
            stores = stores.stream().filter(store -> merchantId.equals(store.merchantId())).toList();
            if (stores.isEmpty()) {
                throw new BusinessException(403, "所选门店不属于当前商家账号");
            }
        }

        long active = stores.stream().filter(store -> "ACTIVE".equals(store.approvalStatus())).count();
        long open = stores.stream().filter(store -> "ACTIVE".equals(store.approvalStatus()) && store.open()).count();
        long attention = stores.size() - active;
        List<CopilotInsightResult.Item> items = stores.stream().limit(20).map(this::toItem).toList();
        CopilotInsightResult data = new CopilotInsightResult(
                name(), "门店运行状态", LocalDateTime.now(),
                List.of("服务端本人门店归属", "门店审核与营业状态"),
                List.of(
                        new CopilotInsightResult.Metric("门店数", String.valueOf(stores.size()), "info"),
                        new CopilotInsightResult.Metric("审核通过", String.valueOf(active), "success"),
                        new CopilotInsightResult.Metric("营业中", String.valueOf(open), "success"),
                        new CopilotInsightResult.Metric("待处理状态", String.valueOf(attention), attention == 0 ? "success" : "warning")
                ),
                items, List.of(),
                new CopilotInsightResult.Navigation("打开店铺管理", "/merchant/shop"),
                "状态来自本人门店实时查询；本工具不会开店、打烊或修改店铺资料。"
        );
        return ActionResult.success(name(), data, List.of());
    }

    private CopilotInsightResult.Item toItem(MerchantAssistantStoreDTO store) {
        String status = statusLabel(store.approvalStatus());
        String operation = "ACTIVE".equals(store.approvalStatus()) ? (store.open() ? "营业中" : "已打烊") : status;
        return new CopilotInsightResult.Item(
                String.valueOf(store.merchantId()),
                CopilotToolSupport.safeText(store.shopName()),
                "评分 " + CopilotToolSupport.decimal(store.rating()) + " · 更新于 " + CopilotToolSupport.time(store.updatedAt()),
                operation,
                "/merchant/shop"
        );
    }

    private String statusLabel(String status) {
        if (status == null) return "未知状态";
        return switch (status) {
            case "PENDING_REVIEW" -> "待审核";
            case "ACTIVE" -> "审核通过";
            case "DISABLED" -> "已停用";
            case "REJECTED" -> "已驳回";
            default -> "未知状态";
        };
    }
}
