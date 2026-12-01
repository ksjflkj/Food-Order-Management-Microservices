package com.foodorder.aichat.assistant.tool.catalog;

import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantReference;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.MerchantAssistantClient;
import com.foodorder.aichat.client.dto.AssistantMerchantDTO;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

@Component
public class GetMerchantTool implements AssistantTool<MerchantDetailRequest> {
    private final MerchantAssistantClient client;

    public GetMerchantTool(MerchantAssistantClient client) {
        this.client = client;
    }

    @Override
    public String name() {
        return "get_merchant";
    }

    @Override
    public String description() {
        return "按商家ID读取已上线商家的公开详情";
    }

    @Override
    public Class<MerchantDetailRequest> inputType() {
        return MerchantDetailRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.PUBLIC_ROLES;
    }

    @Override
    public ActionResult execute(MerchantDetailRequest request, AssistantRequestContext context) {
        AssistantMerchantDTO merchant = CatalogToolSupport.dataOrNull(() -> client.detail(request.getMerchantId()));
        if (merchant == null) {
            throw new com.foodorder.common.exception.BusinessException(404, "商家不存在或已下线");
        }
        AssistantReference reference = new AssistantReference(
                "MERCHANT", merchant.getId().toString(), merchant.getShopName(),
                "/app/merchant/" + merchant.getId()
        );
        return ActionResult.success(name(), merchant, List.of(reference));
    }
}
