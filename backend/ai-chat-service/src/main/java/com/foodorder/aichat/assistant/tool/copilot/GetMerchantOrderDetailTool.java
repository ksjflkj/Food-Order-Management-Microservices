package com.foodorder.aichat.assistant.tool.copilot;

import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantReference;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.OrderContextClient;
import com.foodorder.aichat.client.dto.MerchantAssistantOrderDetailDTO;
import com.foodorder.common.constant.OrderRefundStatus;
import com.foodorder.common.exception.BusinessException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Component
@ConditionalOnProperty(prefix = "ai.assistant", name = "merchant-read-tools-enabled", havingValue = "true", matchIfMissing = true)
public class GetMerchantOrderDetailTool implements AssistantTool<MerchantOrderDetailRequest> {
    private final OrderContextClient orderClient;

    public GetMerchantOrderDetailTool(OrderContextClient orderClient) {
        this.orderClient = orderClient;
    }

    @Override
    public String name() {
        return "get_merchant_order_detail";
    }

    @Override
    public String description() {
        return "只读查询当前商家账号本人门店的一笔订单详情；orderId可省略并使用当前订单页面上下文；返回金额、原承诺、最新预计、实际履约、自提保留截止及原退款资源进度，不返回自提码、联系原文、用户或配送隐私信息，不代为确认改约或裁决退款";
    }

    @Override
    public Class<MerchantOrderDetailRequest> inputType() {
        return MerchantOrderDetailRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.MERCHANT_ROLE;
    }

    @Override
    public ActionResult execute(MerchantOrderDetailRequest request, AssistantRequestContext context) {
        Long orderId = request != null && request.getOrderId() != null
                ? request.getOrderId() : context.orderId();
        if (orderId == null || orderId <= 0) {
            throw new BusinessException(400, "请提供要查询的订单ID");
        }
        MerchantAssistantOrderDetailDTO order = CopilotToolSupport.requireData(
                () -> orderClient.assistantMerchantOrderDetail(context.userId(), orderId)
        );
        if (order == null || order.id() == null) {
            throw new BusinessException(503, "商家订单详情暂时不可用");
        }
        List<CopilotInsightResult.Metric> metrics = metrics(order);
        List<MerchantAssistantOrderDetailDTO.Item> orderItems = order.items() == null
                ? List.of() : order.items().stream().filter(item -> item != null).toList();
        List<CopilotInsightResult.Item> items = new ArrayList<>(orderItems.size());
        for (int index = 0; index < orderItems.size(); index++) {
            items.add(toItem(order.id(), orderItems.get(index), index + 1));
        }
        String path = "/merchant/orders/" + order.id();
        AssistantReference reference = new AssistantReference(
                "MERCHANT_ORDER", String.valueOf(order.id()),
                "订单 " + CopilotToolSupport.safeText(order.orderNo()), path
        );
        CopilotInsightResult data = new CopilotInsightResult(
                name(), "订单 " + CopilotToolSupport.safeText(order.orderNo()), LocalDateTime.now(),
                List.of("服务端本人门店归属", "商家订单脱敏详情"),
                metrics, items, List.of(),
                new CopilotInsightResult.Navigation("打开订单详情", path),
                "仅展示本人门店的脱敏订单详情；不包含用户、联系人、电话、地址或原始备注，也不会接单、出餐或审核退款。"
        );
        return ActionResult.success(name(), data, List.of(reference));
    }

    private List<CopilotInsightResult.Metric> metrics(MerchantAssistantOrderDetailDTO order) {
        List<CopilotInsightResult.Metric> metrics = new ArrayList<>();
        metrics.add(new CopilotInsightResult.Metric("门店", CopilotToolSupport.safeText(order.merchantName()), "info"));
        metrics.add(new CopilotInsightResult.Metric("实付金额", CopilotToolSupport.money(order.totalAmount()), "success"));
        metrics.add(new CopilotInsightResult.Metric("订单状态", CopilotToolSupport.orderStatus(order.status()), "info"));
        metrics.add(new CopilotInsightResult.Metric(
                "退款状态", CopilotToolSupport.refundStatus(order.refundStatus()), refundTone(order.refundStatus())
        ));
        var fulfillment=order.fulfillment();
        if(fulfillment!=null) {
            var promise=fulfillment.promise();
            metrics.add(new CopilotInsightResult.Metric("承诺规则",promise!=null && promise.enrolled()
                    ?CopilotToolSupport.safeText(promise.ruleVersion()):"未纳入新承诺规则","info"));
            if(promise!=null && promise.enrolled()) {
                metrics.add(new CopilotInsightResult.Metric("原承诺出餐",time(promise.promisedReadyAt()),"info"));
                metrics.add(new CopilotInsightResult.Metric("最新预计出餐",time(promise.estimatedReadyAt()),"info"));
                if("DELIVERY".equals(fulfillment.fulfillmentMode())) {
                    metrics.add(new CopilotInsightResult.Metric("原承诺送达",time(promise.promisedDeliveryAt()),"info"));
                    metrics.add(new CopilotInsightResult.Metric("最新预计送达",time(promise.estimatedDeliveryAt()),"info"));
                }
            }
            metrics.add(new CopilotInsightResult.Metric("实际出餐",order.readyTime()==null?"尚无记录":order.readyTime().toString(),"info"));
            metrics.add(new CopilotInsightResult.Metric("实际交付",fulfillment.pickedUpTime()!=null?fulfillment.pickedUpTime().toString():
                    fulfillment.deliveredTime()==null?"尚无记录":fulfillment.deliveredTime().toString(),"info"));
            if(fulfillment.pickup()!=null) metrics.add(new CopilotInsightResult.Metric("当前保留截止",time(fulfillment.pickup().effectiveDeadline()),"info"));
            if(fulfillment.refund()!=null) {
                metrics.add(new CopilotInsightResult.Metric("退款收尾",fulfillment.refund().fullRemainingRefundCompleted()?"全部剩余退款及资源处理完成":"以原售后进度为准","info"));
                metrics.add(new CopilotInsightResult.Metric("资源恢复",fulfillment.refund().resourcesCompleted()?"已完成":"尚无完成记录","info"));
            }
            if(fulfillment.nextStep()!=null) metrics.add(new CopilotInsightResult.Metric("下一步",fulfillment.nextStep(),"info"));
        }
        if (hasText(order.refundReasonSummary())) {
            metrics.add(new CopilotInsightResult.Metric("退款原因摘要", CopilotToolSupport.safeText(order.refundReasonSummary()), "warning"));
        }
        if (hasText(order.refundRejectReasonSummary())) {
            metrics.add(new CopilotInsightResult.Metric("拒绝原因摘要", CopilotToolSupport.safeText(order.refundRejectReasonSummary()), "warning"));
        }
        return List.copyOf(metrics);
    }

    private String time(java.time.OffsetDateTime value) {
        return value==null?"尚无记录":value.atZoneSameInstant(java.time.ZoneId.of("Asia/Shanghai")).toOffsetDateTime().toString();
    }

    private CopilotInsightResult.Item toItem(
            Long orderId,
            MerchantAssistantOrderDetailDTO.Item item,
            int index
    ) {
        String sku = hasText(item.skuName()) ? " · " + CopilotToolSupport.safeText(item.skuName()) : "";
        return new CopilotInsightResult.Item(
                orderId + "-item-" + index,
                CopilotToolSupport.safeText(item.dishName()) + sku,
                CopilotToolSupport.money(item.price()) + " × " + CopilotToolSupport.zero(item.quantity())
                        + " = " + CopilotToolSupport.money(item.amount()),
                "订单菜品",
                "/merchant/orders/" + orderId
        );
    }

    private String refundTone(String status) {
        if (OrderRefundStatus.NONE.equals(OrderRefundStatus.normalize(status))) {
            return "success";
        }
        return OrderRefundStatus.REFUNDED.equals(status) ? "info" : "warning";
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
