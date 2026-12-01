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
public class SearchMerchantsTool implements AssistantTool<SearchMerchantsRequest> {
    private final MerchantAssistantClient client;

    public SearchMerchantsTool(MerchantAssistantClient client) {
        this.client = client;
    }

    @Override
    public String name() {
        return "search_merchants";
    }

    @Override
    public String description() {
        return "按店名关键词搜索已上线商家，返回最多10条公开信息；用户询问有哪些店或找店时使用";
    }

    @Override
    public Class<SearchMerchantsRequest> inputType() {
        return SearchMerchantsRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.PUBLIC_ROLES;
    }

    @Override
    public ActionResult execute(SearchMerchantsRequest request, AssistantRequestContext context) {
        List<AssistantMerchantDTO> merchants = CatalogToolSupport.dataOrNull(
                () -> client.search(request.getKeyword(), request.getLimit())
        );
        List<AssistantMerchantDTO> safeMerchants = merchants == null ? List.of() : merchants.stream().limit(10).toList();
        List<AssistantReference> references = safeMerchants.stream()
                .map(merchant -> new AssistantReference(
                        "MERCHANT", merchant.getId().toString(), merchant.getShopName(),
                        "/app/merchant/" + merchant.getId()
                ))
                .toList();
        return ActionResult.success(name(), safeMerchants, references);
    }
}
