package com.foodorder.aichat.assistant.tool.refund;

import com.foodorder.aichat.assistant.AssistantRemoteCall;
import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.OrderActionClient;
import com.foodorder.aichat.client.dto.AssistantRefundEligibilityDTO;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

@Component
public class GetRefundEligibilityTool implements AssistantTool<RefundEligibilityRequest> {
    private final OrderActionClient client;

    public GetRefundEligibilityTool(OrderActionClient client) {
        this.client = client;
    }

    @Override
    public String name() {
        return "get_refund_eligibility";
    }

    @Override
    public String description() {
        return "查询当前用户本人订单的退款资格、标准原因、申请期限和真实处理状态；不会提交申请";
    }

    @Override
    public Class<RefundEligibilityRequest> inputType() {
        return RefundEligibilityRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.USER_ROLE;
    }

    @Override
    public ActionResult execute(RefundEligibilityRequest request, AssistantRequestContext context) {
        AssistantRefundEligibilityDTO eligibility = AssistantRemoteCall.requireData(
                () -> client.refundEligibility(context.userId(), request.getOrderId()),
                "退款资格查询服务暂时不可用"
        );
        return ActionResult.success(
                name(),
                eligibility.processMessage(),
                eligibility,
                List.of(RefundToolSupport.orderReference(
                        eligibility.orderId(), eligibility.orderNo(), eligibility.orderPath()
                ))
        );
    }
}
