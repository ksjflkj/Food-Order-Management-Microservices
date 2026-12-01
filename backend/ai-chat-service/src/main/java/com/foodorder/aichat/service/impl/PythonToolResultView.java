package com.foodorder.aichat.service.impl;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.client.dto.AiEngineStepRequest.ToolResult;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Set;

/** 显式字段视图；确认令牌、联系方式、地址、凭证和任意链接不进入模型上下文。 */
public class PythonToolResultView {
    private static final Set<String> MERCHANT = Set.of("id", "shopName", "description", "isOpen", "rating");
    private static final Set<String> DISH = Set.of("id", "merchantId", "categoryId", "categoryName", "name",
            "price", "originalPrice", "description", "sales", "stock", "specGroups", "skus");
    private static final Set<String> ORDER = Set.of("id", "orderNo", "merchantId", "merchantName", "totalAmount",
            "status", "refundStatus", "refundMode", "createTime", "expireTime", "afterSalesDeadline", "items");
    private static final Set<String> NESTED = Set.of("id", "dishId", "skuId", "name", "dishName", "skuName",
            "price", "quantity", "amount", "stock", "selectedSpecs", "options", "optionName", "groupName");
    private static final Map<String, Set<String>> FIELDS = Map.of(
            "search_merchants", MERCHANT, "get_merchant", MERCHANT,
            "search_dishes", DISH, "get_dish_detail", DISH,
            "get_user_orders", ORDER, "get_order_detail", ORDER);
    private final ObjectMapper mapper;

    public PythonToolResultView(ObjectMapper mapper) {
        this.mapper = mapper.copy().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    public ToolResult view(String callId, ActionResult result) {
        String status = result.success() ? "ok" : switch (result.code()) {
            case "FORBIDDEN" -> "forbidden";
            case "NOT_FOUND" -> "not_found";
            case "INVALID_ARGUMENTS" -> "invalid_arguments";
            case "UNKNOWN" -> "unknown";
            default -> "unavailable";
        };
        JsonNode data = result.success() ? project(mapper.valueToTree(result.data()),
                FIELDS.getOrDefault(result.toolName(), Set.of()), 0, "") : null;
        return new ToolResult(callId, result.toolName(), status, result.toolName(), data);
    }

    private JsonNode project(JsonNode node, Set<String> fields, int depth, String fieldName) {
        if (node == null || node.isNull() || depth > 5) { return mapper.nullNode(); }
        if (node.isArray()) {
            ArrayNode result = mapper.createArrayNode();
            for (int i = 0; i < Math.min(10, node.size()); i++) {
                result.add(project(node.get(i), fields, depth + 1, fieldName));
            }
            return result;
        }
        if (node.isObject()) {
            ObjectNode result = mapper.createObjectNode();
            node.fields().forEachRemaining(entry -> {
                if (fields.contains(entry.getKey())) {
                    result.set(entry.getKey(), project(entry.getValue(), NESTED, depth + 1, entry.getKey()));
                }
            });
            return result;
        }
        if (node.isFloatingPointNumber()) { return TextNode.valueOf(node.decimalValue().toPlainString()); }
        if (node.isIntegralNumber() && ("id".equals(fieldName) || fieldName.endsWith("Id"))) {
            return TextNode.valueOf(node.asText());
        }
        if (node.isTextual()) {
            String text = node.textValue();
            if (fieldName.endsWith("Time") || fieldName.endsWith("Deadline")) {
                try { text = LocalDateTime.parse(text).atOffset(ZoneOffset.ofHours(8))
                        .format(java.time.format.DateTimeFormatter.ISO_OFFSET_DATE_TIME); }
                catch (java.time.format.DateTimeParseException ignored) { /* 已带时区的时间保持原样。 */ }
            }
            return TextNode.valueOf(text.length() <= 500 ? text : text.substring(0, 450) + "[字段内容已截断]");
        }
        return node;
    }
}
