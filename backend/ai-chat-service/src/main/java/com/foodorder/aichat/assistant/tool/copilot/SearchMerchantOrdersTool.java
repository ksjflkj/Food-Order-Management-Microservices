package com.foodorder.aichat.assistant.tool.copilot;

import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantReference;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.OrderContextClient;
import com.foodorder.aichat.client.dto.MerchantAssistantOrderSearchDTO;
import com.foodorder.common.constant.OrderRefundStatus;
import com.foodorder.common.exception.BusinessException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Set;

@Component
@ConditionalOnProperty(prefix = "ai.assistant", name = "merchant-read-tools-enabled", havingValue = "true", matchIfMissing = true)
public class SearchMerchantOrdersTool implements AssistantTool<MerchantOrderSearchRequest> {
    private final OrderContextClient orderClient;

    public SearchMerchantOrdersTool(OrderContextClient orderClient) {
        this.orderClient = orderClient;
    }

    @Override
    public String name() {
        return "search_merchant_orders";
    }

    @Override
    public String description() {
        return "检索当前商家账号本人有效门店的订单；可按门店、履约状态、退款状态、订单号关键词和不超过31天的创建时间筛选，最多返回10条；只读且不返回用户或配送隐私信息";
    }

    @Override
    public Class<MerchantOrderSearchRequest> inputType() {
        return MerchantOrderSearchRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.MERCHANT_ROLE;
    }

    @Override
    public ActionResult execute(MerchantOrderSearchRequest request, AssistantRequestContext context) {
        MerchantOrderSearchRequest safeRequest = request == null ? new MerchantOrderSearchRequest() : request;
        int limit = safeRequest.getLimit() == null ? 10 : safeRequest.getLimit();
        if (limit < 1 || limit > 10) {
            throw new BusinessException(400, "订单查询数量必须在1到10之间");
        }
        String keyword = normalizeKeyword(safeRequest.getKeyword());
        LocalDateTime createdFrom = parseDate(safeRequest.getCreatedFrom(), "订单查询开始时间格式非法");
        LocalDateTime createdTo = parseDate(safeRequest.getCreatedTo(), "订单查询结束时间格式非法");
        validateRange(createdFrom, createdTo);
        Long merchantId = CopilotToolSupport.scopeMerchantId(safeRequest.getMerchantId(), context);
        MerchantAssistantOrderSearchDTO result = CopilotToolSupport.requireData(
                () -> orderClient.assistantMerchantOrders(
                        context.userId(), merchantId,
                        enumName(safeRequest.getStatus()), enumName(safeRequest.getRefundStatus()),
                        keyword, formatDate(createdFrom), formatDate(createdTo), limit
                )
        );
        if (result == null) {
            throw new BusinessException(503, "商家订单查询暂时不可用");
        }
        List<MerchantAssistantOrderSearchDTO.Item> orders = result.items() == null
                ? List.of()
                : result.items().stream()
                        .filter(order -> order != null && order.id() != null)
                        .limit(limit)
                        .toList();
        List<CopilotInsightResult.Item> items = orders.stream().map(this::toItem).toList();
        List<AssistantReference> references = orders.stream().map(this::toReference).toList();
        long total = Math.max(0L, result.total());
        CopilotInsightResult data = new CopilotInsightResult(
                name(), "商家订单查询", LocalDateTime.now(),
                List.of("服务端本人门店归属", "商家订单脱敏检索"),
                List.of(
                        new CopilotInsightResult.Metric("匹配订单", String.valueOf(total), "info"),
                        new CopilotInsightResult.Metric("本次展示", String.valueOf(items.size()), "info")
                ),
                items, List.of(),
                new CopilotInsightResult.Navigation("打开订单管理", "/merchant/orders"),
                "仅查询本人有效门店，结果按创建时间和订单ID倒序；不包含用户、联系人、电话、地址或原始备注，也不会处理订单。"
        );
        return ActionResult.success(name(), data, references);
    }

    private CopilotInsightResult.Item toItem(MerchantAssistantOrderSearchDTO.Item order) {
        return new CopilotInsightResult.Item(
                String.valueOf(order.id()),
                "订单 " + CopilotToolSupport.safeText(order.orderNo()),
                CopilotToolSupport.safeText(order.merchantName()) + " · "
                        + CopilotToolSupport.money(order.totalAmount()) + " · "
                        + CopilotToolSupport.time(order.createTime()),
                orderBadge(order),
                orderPath(order.id())
        );
    }

    private AssistantReference toReference(MerchantAssistantOrderSearchDTO.Item order) {
        return new AssistantReference(
                "MERCHANT_ORDER", String.valueOf(order.id()),
                "订单 " + CopilotToolSupport.safeText(order.orderNo()), orderPath(order.id())
        );
    }

    private String orderBadge(MerchantAssistantOrderSearchDTO.Item order) {
        if (!OrderRefundStatus.NONE.equals(OrderRefundStatus.normalize(order.refundStatus()))) {
            return CopilotToolSupport.refundStatus(order.refundStatus());
        }
        return CopilotToolSupport.orderStatus(order.status());
    }

    private String normalizeKeyword(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return null;
        }
        String normalized = keyword.trim();
        if (normalized.length() > 64) {
            throw new BusinessException(400, "订单搜索关键词不能超过64个字符");
        }
        return normalized;
    }

    private LocalDateTime parseDate(String value, String message) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(value.trim(), DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        } catch (DateTimeParseException ex) {
            throw new BusinessException(400, message);
        }
    }

    private void validateRange(LocalDateTime from, LocalDateTime to) {
        if ((from == null) != (to == null)) {
            throw new BusinessException(400, "订单查询开始时间和结束时间必须同时提供");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new BusinessException(400, "订单查询开始时间不能晚于结束时间");
        }
        if (from != null && to != null && Duration.between(from, to).compareTo(Duration.ofDays(31)) > 0) {
            throw new BusinessException(400, "订单查询时间跨度不能超过31天");
        }
    }

    private String formatDate(LocalDateTime value) {
        return value == null ? null : value.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
    }

    private String enumName(Enum<?> value) {
        return value == null ? null : value.name();
    }

    private String orderPath(Long orderId) {
        return "/merchant/orders/" + orderId;
    }
}
