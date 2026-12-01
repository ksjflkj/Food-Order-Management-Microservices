package com.foodorder.aichat.assistant.tool.order;

import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.AssistantRemoteCall;
import com.foodorder.aichat.assistant.tool.AssistantReference;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.OrderActionClient;
import com.foodorder.aichat.client.dto.AssistantOrderPreviewCommand;
import com.foodorder.aichat.client.dto.AssistantOrderPreviewDTO;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

@Component
public class PreviewOrderTool implements AssistantTool<OrderPreviewRequest> {
    private final OrderActionClient client;

    public PreviewOrderTool(OrderActionClient client) {
        this.client = client;
    }

    @Override
    public String name() {
        return "preview_order";
    }

    @Override
    public String description() {
        return "按用户明确选择的 addressId 和可选 couponId 读取当前购物车并生成真实订单预览；不扣库存、不核销优惠券、不创建订单";
    }

    @Override
    public Class<OrderPreviewRequest> inputType() {
        return OrderPreviewRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.USER_ROLE;
    }

    @Override
    public ActionResult execute(OrderPreviewRequest request, AssistantRequestContext context) {
        AssistantOrderPreviewDTO preview = AssistantRemoteCall.requireData(
                () -> client.previewOrder(
                        context.userId(),
                        new AssistantOrderPreviewCommand(
                                request.getAddressId(), request.getCouponId(), request.getRemark(), request.getFulfillmentMode()
                        )
                ),
                "订单预览服务暂时不可用"
        );
        return ActionResult.success(name(), preview, List.of(merchantReference(preview)));
    }

    private AssistantReference merchantReference(AssistantOrderPreviewDTO preview) {
        return new AssistantReference(
                "MERCHANT",
                preview.merchantId().toString(),
                preview.merchantName(),
                "/app/merchant/" + preview.merchantId()
        );
    }
}
