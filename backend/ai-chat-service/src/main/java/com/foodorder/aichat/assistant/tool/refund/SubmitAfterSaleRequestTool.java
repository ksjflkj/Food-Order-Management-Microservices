package com.foodorder.aichat.assistant.tool.refund;

import com.foodorder.aichat.assistant.action.*;
import com.foodorder.aichat.assistant.tool.*;
import org.springframework.stereotype.Component;
import java.util.*;

@Component
public class SubmitAfterSaleRequestTool implements AssistantTool<AfterSalePreviewRequest> {
    private final PreviewAfterSaleTool preview;
    private final AssistantActionService actions;
    public SubmitAfterSaleRequestTool(PreviewAfterSaleTool preview,AssistantActionService actions) { this.preview=preview; this.actions=actions; }
    public String name() { return "submit_after_sale_request"; }
    public String description() { return "重新取得服务端预览并生成需用户点击确认的独立售后申请提案，绑定原商品数量、费用、原因、金额摘要和售后/履约版本。不会直接申请或退款。"; }
    public Class<AfterSalePreviewRequest> inputType() { return AfterSalePreviewRequest.class; }
    public Set<String> allowedRoles() { return AssistantRoles.USER_ROLE; }
    public ActionResult execute(AfterSalePreviewRequest request,AssistantRequestContext context) {
        var result=preview.preview(request,context);
        Map<String,Object> summary=new LinkedHashMap<>();
        summary.put("orderId",result.orderId()); summary.put("orderPath","/app/orders/"+result.orderId());
        summary.put("expectedVersion",result.version()); summary.put("expectedFulfillmentVersion",result.fulfillmentVersion());
        summary.put("previewDigest",result.previewDigest());
        // 审计仅保留基础类型；复制为 Map，确保取消和终态回查仍能展示原数量。
        summary.put("items",request.getItems().stream()
                .map(item -> Map.of("orderItemId",item.orderItemId(),"quantity",item.quantity())).toList());
        summary.put("packagingRefund",result.packagingRefund()); summary.put("deliveryRefund",result.deliveryRefund());
        summary.put("goodsRefund",result.goodsRefund()); summary.put("userRefund",result.userRefund()); summary.put("restoreStock",result.restoreStock());
        summary.put("reasonCode",request.getReasonCode().name()); summary.put("reasonDetails",request.getReasonDetails());
        var proposal=context.proposalActionId()==null
                ? actions.createPendingAction(context.userId(),context.role(),AssistantActionType.SUBMIT_AFTER_SALE_REQUEST,summary)
                : actions.createPendingAction(context.userId(),context.role(),AssistantActionType.SUBMIT_AFTER_SALE_REQUEST,summary,context.proposalActionId());
        return ActionResult.success(name(),"售后方案已生成，等待本人确认",proposal,List.of(RefundToolSupport.orderReference(result.orderId(),"#"+result.orderId(),"/app/orders/"+result.orderId())));
    }
}
