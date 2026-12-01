package com.foodorder.notification.sse;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.foodorder.common.trace.TraceIdFilter;
import com.foodorder.notification.vo.NotificationVO;
import org.slf4j.MDC;

import java.util.regex.Pattern;

/**
 * Redis SSE message helpers.
 *
 * <p>The trace id is an optional field on the existing notification JSON rather than a
 * wrapper object. This keeps the wire format readable by already deployed subscribers
 * (Spring Boot's mapper ignores the newly added field), while new subscribers can restore
 * the tracing context. Messages produced before this field was introduced remain valid.
 */
final class NotificationStreamPayload {
    static final String TRACE_ID_FIELD = TraceIdFilter.TRACE_ID_KEY;
    static final String PUBLISHED_AT_FIELD = "publishedAtEpochMillis";
    private static final Pattern SAFE_TRACE_ID = Pattern.compile("^[A-Za-z0-9-]{1,64}$");

    private NotificationStreamPayload() {
    }

    static String serialize(ObjectMapper objectMapper, NotificationVO notification)
            throws JsonProcessingException {
        JsonNode root = objectMapper.valueToTree(notification);
        if (!(root instanceof ObjectNode objectNode)) {
            // publish(null) was never a valid business event, but preserve the old
            // best-effort behaviour instead of failing while adding the metadata.
            return objectMapper.writeValueAsString(notification);
        }

        String traceId = safeTraceId(MDC.get(TRACE_ID_FIELD));
        if (traceId != null) {
            objectNode.put(TRACE_ID_FIELD, traceId);
        }
        objectNode.put(PUBLISHED_AT_FIELD, System.currentTimeMillis());
        return objectMapper.writeValueAsString(objectNode);
    }

    static String extractTraceId(JsonNode root) {
        if (root == null || !root.isObject()) {
            return null;
        }
        return safeTraceId(root.get(TRACE_ID_FIELD));
    }

    static NotificationVO toNotification(ObjectMapper objectMapper, JsonNode root)
            throws JsonProcessingException {
        if (!(root instanceof ObjectNode objectNode)) {
            throw new IllegalArgumentException("notification stream payload must be a JSON object");
        }
        // Do not mutate the tree retained by callers; traceId is transport metadata and
        // must never be exposed in the SSE event data sent to clients.
        ObjectNode notificationNode = objectNode.deepCopy();
        notificationNode.remove(TRACE_ID_FIELD);
        notificationNode.remove(PUBLISHED_AT_FIELD);
        return objectMapper.treeToValue(notificationNode, NotificationVO.class);
    }

    static Long extractPublishedAtEpochMillis(JsonNode root) {
        if (root == null || !root.isObject()) {
            return null;
        }
        JsonNode node = root.get(PUBLISHED_AT_FIELD);
        if (node == null || !node.isIntegralNumber()) {
            return null;
        }
        long value = node.longValue();
        return value > 0 ? value : null;
    }

    static String safeTraceId(JsonNode node) {
        return node == null || node.isNull() ? null : safeTraceId(node.asText(null));
    }

    static String safeTraceId(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        return SAFE_TRACE_ID.matcher(normalized).matches() ? normalized : null;
    }
}
