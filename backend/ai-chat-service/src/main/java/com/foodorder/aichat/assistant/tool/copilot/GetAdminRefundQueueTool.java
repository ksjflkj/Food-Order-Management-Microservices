package com.foodorder.aichat.assistant.tool.copilot;

import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantReference;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.OrderContextClient;
import com.foodorder.aichat.client.dto.AdminAssistantRefundQueueDTO;
import com.foodorder.common.exception.BusinessException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;

@Component
@ConditionalOnProperty(prefix = "ai.assistant", name = "admin-read-tools-enabled", havingValue = "true", matchIfMissing = true)
public class GetAdminRefundQueueTool implements AssistantTool<AdminRefundQueueRequest> {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    private final OrderContextClient orderClient;

    public GetAdminRefundQueueTool(OrderContextClient orderClient) { this.orderClient = orderClient; }

    @Override public String name() { return "get_admin_refund_queue"; }
    @Override public String description() {
        return "按管理员权限查询旧整单退款队列和状态金额摘要；不包含独立售后申请，独立售后需使用售后工作台查询。只读，不审核、不仲裁、不触发退款";
    }
    @Override public Class<AdminRefundQueueRequest> inputType() { return AdminRefundQueueRequest.class; }
    @Override public Set<String> allowedRoles() { return AssistantRoles.ADMIN_ROLE; }

    @Override
    public ActionResult execute(AdminRefundQueueRequest request, AssistantRequestContext context) {
        AdminRefundQueueRequest input = request == null ? new AdminRefundQueueRequest() : request;
        validate(input);
        int limit = input.getLimit() == null ? 10 : input.getLimit();
        AdminAssistantRefundQueueDTO data = CopilotToolSupport.requireData(() -> orderClient.adminRefundQueue(
                context.userId(), context.role(), normalize(input.getStatus()), input.getMerchantId(),
                format(input.getFrom()), format(input.getTo()), input.getMinAmount(), input.getMaxAmount(), limit
        ));
        List<AssistantReference> refs = data.items().stream()
                .filter(item -> item != null && item.orderId() != null)
                .map(item -> new AssistantReference("ADMIN_ORDER", String.valueOf(item.orderId()),
                        "订单 " + CopilotToolSupport.safeText(item.orderNo()), "/admin/orders/" + item.orderId()))
                .toList();
        CopilotInsightResult result = new CopilotInsightResult(
                name(), "整单退款队列", safeTime(data.queriedAt()),
                List.of("订单服务整单退款状态聚合", "当前筛选条件和有界明细"),
                List.of(
                        metric("退款总数", data.total(), "info"),
                        metric("待商家审核", data.pendingCount(), data.pendingCount() == 0 ? "success" : "warning"),
                        metric("平台仲裁中", data.arbitratingCount(), data.arbitratingCount() == 0 ? "success" : "danger"),
                        metric("退款处理中", data.processingCount(), data.processingCount() == 0 ? "success" : "warning"),
                        metric("已驳回", data.rejectedCount(), "info"),
                        metric("已退款", data.refundedCount(), "success"),
                        new CopilotInsightResult.Metric("待处理订单金额", CopilotToolSupport.money(data.pendingAmount()),
                                CopilotToolSupport.zero(data.pendingAmount()).signum() == 0 ? "success" : "warning"),
                        new CopilotInsightResult.Metric("最老待处理", oldestPendingLabel(data.oldestPendingMinutes()),
                                data.oldestPendingMinutes() == null ? "success" : "warning")
                ),
                data.items().stream().filter(item -> item != null && item.orderId() != null).map(this::item).toList(),
                List.of(),
                new CopilotInsightResult.Navigation("打开退款订单", "/admin/orders"),
                "仅展示当前筛选范围内的只读整单退款队列；独立售后申请请查看售后工作台。不会审核、不会仲裁，也不会触发资金退款。"
        );
        return ActionResult.success(name(), result, refs);
    }

    private CopilotInsightResult.Metric metric(String label, long value, String tone) {
        return new CopilotInsightResult.Metric(label, String.valueOf(value), tone);
    }

    private String oldestPendingLabel(Long minutes) {
        if (minutes == null) return "暂无待处理";
        long days = minutes / (24 * 60);
        long hours = minutes % (24 * 60) / 60;
        if (days > 0) return days + " 天 " + hours + " 小时";
        if (hours > 0) return hours + " 小时 " + minutes % 60 + " 分钟";
        return minutes + " 分钟";
    }

    private CopilotInsightResult.Item item(AdminAssistantRefundQueueDTO.Item item) {
        return new CopilotInsightResult.Item(
                String.valueOf(item.orderId()),
                "订单 " + CopilotToolSupport.safeText(item.orderNo()),
                CopilotToolSupport.safeText(item.merchantName()) + " · "
                        + "订单金额 " + CopilotToolSupport.money(item.orderAmount()) + " · "
                        + CopilotToolSupport.refundStatus(item.refundStatus()),
                CopilotToolSupport.safeText(item.attentionType()),
                "/admin/orders/" + item.orderId()
        );
    }

    private void validate(AdminRefundQueueRequest input) {
        if ((input.getFrom() == null) != (input.getTo() == null)) {
            throw new BusinessException(400, "开始时间和结束时间必须同时提供");
        }
        if (input.getFrom() != null && input.getFrom().isAfter(input.getTo())) {
            throw new BusinessException(400, "开始时间不能晚于结束时间");
        }
        if (input.getFrom() != null && input.getTo().isAfter(input.getFrom().plusDays(31))) {
            throw new BusinessException(400, "查询时间跨度不能超过31天");
        }
        if (input.getMinAmount() != null && input.getMaxAmount() != null
                && input.getMinAmount().compareTo(input.getMaxAmount()) > 0) {
            throw new BusinessException(400, "最小金额不能大于最大金额");
        }
    }

    private String normalize(String value) { return value == null || value.isBlank() ? null : value.trim().toUpperCase(); }
    private String format(LocalDateTime value) { return value == null ? null : value.format(TIME); }
    private LocalDateTime safeTime(LocalDateTime value) { return value == null ? LocalDateTime.now() : value; }
}
