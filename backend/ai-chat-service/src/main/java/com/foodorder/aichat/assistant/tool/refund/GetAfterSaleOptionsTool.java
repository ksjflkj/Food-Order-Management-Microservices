package com.foodorder.aichat.assistant.tool.refund;

import com.foodorder.aichat.assistant.AssistantRemoteCall;
import com.foodorder.aichat.assistant.tool.*;
import com.foodorder.aichat.client.OrderActionClient;
import org.springframework.stereotype.Component;
import java.util.*;

@Component
public class GetAfterSaleOptionsTool implements AssistantTool<RefundEligibilityRequest> {
    private final OrderActionClient client;
    public GetAfterSaleOptionsTool(OrderActionClient client) { this.client=client; }
    public String name() { return "get_after_sale_options"; }
    public String description() { return "先查询本人订单是否使用独立售后协议及剩余商品数量、费用和版本；只读。enabled为true时使用独立售后预览与确认工具。"; }
    public Class<RefundEligibilityRequest> inputType() { return RefundEligibilityRequest.class; }
    public Set<String> allowedRoles() { return AssistantRoles.USER_ROLE; }
    public ActionResult execute(RefundEligibilityRequest request,AssistantRequestContext context) {
        var result=AssistantRemoteCall.requireData(() -> client.afterSaleOptions(context.userId(),request.getOrderId()),"售后选项暂不可用");
        return ActionResult.success(name(),"已查询售后选项",result,List.of(RefundToolSupport.orderReference(request.getOrderId(),"#"+request.getOrderId(),"/app/orders/"+request.getOrderId())));
    }
}
