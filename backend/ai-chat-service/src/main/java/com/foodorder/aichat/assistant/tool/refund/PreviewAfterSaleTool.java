package com.foodorder.aichat.assistant.tool.refund;

import com.foodorder.aichat.assistant.AssistantRemoteCall;
import com.foodorder.aichat.assistant.tool.*;
import com.foodorder.aichat.client.OrderActionClient;
import com.foodorder.aichat.client.dto.AfterSalePreviewDTO;
import org.springframework.stereotype.Component;
import java.util.*;

@Component
public class PreviewAfterSaleTool implements AssistantTool<AfterSalePreviewRequest> {
    private final OrderActionClient client;
    public PreviewAfterSaleTool(OrderActionClient client) { this.client=client; }
    public String name() { return "preview_after_sale"; }
    public String description() { return "按用户明确选择的原商品数量、独立费用和原因取得服务端退款预览。先查售后选项；不申请、不退款，不读取或提交隐私凭证。"; }
    public Class<AfterSalePreviewRequest> inputType() { return AfterSalePreviewRequest.class; }
    public Set<String> allowedRoles() { return AssistantRoles.USER_ROLE; }
    public ActionResult execute(AfterSalePreviewRequest request,AssistantRequestContext context) {
        return ActionResult.success(name(),"售后方案已预览，尚未提交",preview(request,context),List.of());
    }
    AfterSalePreviewDTO preview(AfterSalePreviewRequest request,AssistantRequestContext context) {
        return AssistantRemoteCall.requireData(() -> client.previewAfterSale(context.userId(),request.getOrderId(),request.command("ai-preview-"+UUID.randomUUID())),"售后预览暂不可用");
    }
}
