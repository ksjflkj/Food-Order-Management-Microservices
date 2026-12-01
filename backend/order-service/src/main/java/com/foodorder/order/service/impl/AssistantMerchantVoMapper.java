package com.foodorder.order.service.impl;

import com.foodorder.order.entity.Order;
import com.foodorder.order.entity.OrderItem;
import com.foodorder.order.dto.AssistantMerchantTopDishRowDTO;
import com.foodorder.order.vo.AssistantMerchantOrderDetailVO;
import com.foodorder.order.vo.AssistantMerchantOrderSummaryVO;
import com.foodorder.order.vo.AssistantMerchantOrderWorkbenchVO;
import com.foodorder.order.vo.AssistantMerchantSalesTrendVO;
import org.mapstruct.Context;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

import java.util.List;
import java.util.regex.Pattern;

/** 助手只输出受限业务快照；新增 VO 字段必须显式检查映射与脱敏，不能直接复用普通订单详情。 */
@Mapper(unmappedTargetPolicy = ReportingPolicy.ERROR)
abstract class AssistantMerchantVoMapper {
    static final AssistantMerchantVoMapper INSTANCE = Mappers.getMapper(AssistantMerchantVoMapper.class);

    private static final int TEXT_LIMIT = 160;
    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "(?i)(?<![a-z0-9._%+-])[a-z0-9._%+-]+@[a-z0-9.-]+\\.[a-z]{2,}(?![a-z0-9._%+-])");
    private static final Pattern ID_CARD_PATTERN = Pattern.compile(
            "(?<![0-9A-Za-z])(?:\\d{17}[0-9Xx]|\\d{15})(?![0-9A-Za-z])");
    private static final Pattern MOBILE_PATTERN = Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");

    @Mapping(target = "merchantName", source = "merchantName", qualifiedByName = "compactText")
    @Mapping(target = "status", expression = "java(policy.fulfillmentStatus(order))")
    @Mapping(target = "refundStatus", expression = "java(policy.refundStatus(order))")
    abstract AssistantMerchantOrderSummaryVO toSummary(Order order, @Context OrderLifecyclePolicy policy);

    @Mapping(target = "merchantName", source = "order.merchantName", qualifiedByName = "compactText")
    @Mapping(target = "status", expression = "java(policy.fulfillmentStatus(order))")
    @Mapping(target = "refundStatus", expression = "java(policy.refundStatus(order))")
    @Mapping(target = "refundMode", expression = "java(policy.refundMode(order))")
    @Mapping(target = "refundReasonSummary", source = "order.refundReason", qualifiedByName = "compactSensitiveText")
    @Mapping(target = "refundRejectReasonSummary", source = "order.refundRejectReason", qualifiedByName = "compactSensitiveText")
    @Mapping(target = "fulfillment", expression = "java(fulfillment)")
    @Mapping(target = "items", source = "items")
    abstract AssistantMerchantOrderDetailVO toDetail(
            Order order, List<OrderItem> items, @Context OrderLifecyclePolicy policy,
            @Context com.foodorder.order.vo.FulfillmentSummaryVO fulfillment);

    @Mapping(target = "dishName", source = "dishName", qualifiedByName = "compactText")
    @Mapping(target = "skuName", source = "skuName", qualifiedByName = "compactText")
    abstract AssistantMerchantOrderDetailVO.Item toItem(OrderItem item);

    List<AssistantMerchantOrderDetailVO.Item> toItems(List<OrderItem> items) {
        // 保留旧装配器 stream().toList() 的只读明细，避免生成器默认的 ArrayList 改变返回契约。
        return items.stream().map(this::toItem).toList();
    }

    @Mapping(target = "merchantName", source = "order.merchantName", qualifiedByName = "compactText")
    @Mapping(target = "status", expression = "java(policy.fulfillmentStatus(order))")
    @Mapping(target = "refundStatus", expression = "java(policy.refundStatus(order))")
    @Mapping(target = "createdAt", source = "order.createTime")
    abstract AssistantMerchantOrderWorkbenchVO.Item toWorkbenchItem(
            Order order, String attentionType, long waitingMinutes, @Context OrderLifecyclePolicy policy);

    @Mapping(target = "dishName", source = "dishName", qualifiedByName = "compactText")
    @Mapping(target = "salesAmount", source = "salesAmount", defaultExpression = "java(java.math.BigDecimal.ZERO)")
    abstract AssistantMerchantSalesTrendVO.TopDish toTopDish(AssistantMerchantTopDishRowDTO row);

    @Named("compactText")
    static String compactText(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String compact = value.replaceAll("[\\r\\n]+", " ")
                .replace('`', '\'')
                .trim();
        return compact.length() <= TEXT_LIMIT ? compact : compact.substring(0, TEXT_LIMIT) + "…";
    }

    @Named("compactSensitiveText")
    static String compactSensitiveText(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        // 先脱敏再截断，否则位于边界的号码可能只剩半截，绕过完整模式匹配。
        String redacted = ID_CARD_PATTERN.matcher(value).replaceAll("[身份证已隐藏]");
        redacted = MOBILE_PATTERN.matcher(redacted).replaceAll("[手机号已隐藏]");
        redacted = EMAIL_PATTERN.matcher(redacted).replaceAll("[邮箱已隐藏]");
        return compactText(redacted);
    }
}
