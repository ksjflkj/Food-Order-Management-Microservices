package com.foodorder.aichat.assistant.audit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.foodorder.aichat.assistant.action.AssistantActionStatus;
import com.foodorder.aichat.assistant.action.AssistantActionType;
import com.foodorder.aichat.assistant.action.PendingAction;
import com.foodorder.common.exception.BusinessException;
import org.springframework.stereotype.Repository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Repository
public class MybatisAssistantActionAuditRepository implements AssistantActionAuditRepository {
    private static final TypeReference<Map<String, Object>> SUMMARY_TYPE = new TypeReference<>() {
    };
    private static final Set<String> SENSITIVE_FIELDS = Set.of(
            "address", "fulladdress", "recipientaddress",
            "phone", "mobile", "recipientphone",
            "paymenttoken", "paymentcredential", "confirmationtoken",
            "password", "prompt", "rawprompt", "usermessage", "content", "remark"
    );

    private final AssistantActionLogMapper mapper;
    private final ObjectMapper objectMapper;

    public MybatisAssistantActionAuditRepository(AssistantActionLogMapper mapper, ObjectMapper objectMapper) {
        this.mapper = mapper;
        this.objectMapper = objectMapper;
    }

    @Override
    public void create(PendingAction action) {
        try {
            Map<String, Object> summary = sanitize(action.summary());
            String canonicalRequest = canonicalJson(action.summary());
            String canonicalSummary = canonicalJson(summary);
            AssistantActionLogEntity entity = new AssistantActionLogEntity();
            entity.setActionId(action.actionId());
            entity.setUserId(action.userId());
            entity.setRole(action.role());
            entity.setActionType(action.type().name());
            entity.setResourceType(resourceType(action.type()));
            entity.setResourceId(resourceId(action.type(), summary));
            entity.setStatus(action.status().name());
            entity.setRequestHash(sha256(action.type().name() + "\n" + canonicalRequest));
            entity.setSummaryJson(canonicalSummary);
            entity.setExpiresAt(toLocalDateTime(action.expiresAt()));
            entity.setCreatedAt(toLocalDateTime(action.createdAt()));
            entity.setUpdatedAt(toLocalDateTime(action.createdAt()));
            if (mapper.insert(entity) != 1) {
                throw new IllegalStateException("Assistant action audit insert did not affect one row");
            }
        } catch (JsonProcessingException | RuntimeException ex) {
            throw unavailable(ex);
        }
    }

    @Override
    public Optional<AssistantActionAuditRecord> find(String actionId) {
        try {
            AssistantActionLogEntity entity = mapper.selectByActionId(actionId);
            return entity == null ? Optional.empty() : Optional.of(toRecord(entity));
        } catch (JsonProcessingException | RuntimeException ex) {
            throw unavailable(ex);
        }
    }

    @Override
    public boolean transition(
            String actionId,
            Long userId,
            String role,
            AssistantActionStatus expectedStatus,
            AssistantActionStatus targetStatus,
            String resultCode,
            String errorCode,
            Instant updatedAt
    ) {
        try {
            int updated = mapper.updateStatus(
                    actionId, userId, role, expectedStatus.name(), targetStatus.name(),
                    resultCode, errorCode, toLocalDateTime(updatedAt)
            );
            if (updated == 1) {
                return true;
            }
            AssistantActionLogEntity current = mapper.selectByActionId(actionId);
            return current != null
                    && current.getUserId().equals(userId)
                    && current.getRole().equals(role)
                    && current.getStatus().equals(targetStatus.name());
        } catch (RuntimeException ex) {
            throw unavailable(ex);
        }
    }

    @Override
    public boolean transitionWithSummary(
            String actionId,
            Long userId,
            String role,
            AssistantActionStatus expectedStatus,
            AssistantActionStatus targetStatus,
            String resultCode,
            String errorCode,
            Map<String, Object> summary,
            Instant updatedAt
    ) {
        try {
            String summaryJson = canonicalJson(sanitize(summary));
            int updated = mapper.updateStatusAndSummary(
                    actionId,
                    userId,
                    role,
                    expectedStatus.name(),
                    targetStatus.name(),
                    resultCode,
                    errorCode,
                    summaryJson,
                    toLocalDateTime(updatedAt)
            );
            if (updated == 1) {
                return true;
            }
            AssistantActionLogEntity current = mapper.selectByActionId(actionId);
            return current != null
                    && current.getUserId().equals(userId)
                    && current.getRole().equals(role)
                    && current.getStatus().equals(targetStatus.name());
        } catch (JsonProcessingException | RuntimeException ex) {
            throw unavailable(ex);
        }
    }

    private AssistantActionAuditRecord toRecord(AssistantActionLogEntity entity) throws JsonProcessingException {
        Map<String, Object> summary = entity.getSummaryJson() == null
                ? Map.of()
                : objectMapper.readValue(entity.getSummaryJson(), SUMMARY_TYPE);
        return new AssistantActionAuditRecord(
                entity.getActionId(),
                entity.getUserId(),
                entity.getRole(),
                AssistantActionType.valueOf(entity.getActionType()),
                entity.getResourceType(),
                entity.getResourceId(),
                AssistantActionStatus.valueOf(entity.getStatus()),
                entity.getRequestHash(),
                summary,
                toInstant(entity.getConfirmationTime()),
                toInstant(entity.getExecutionTime()),
                entity.getResultCode(),
                entity.getErrorCode(),
                toInstant(entity.getCreatedAt()),
                toInstant(entity.getUpdatedAt()),
                toInstant(entity.getExpiresAt())
        );
    }

    private Map<String, Object> sanitize(Map<String, Object> source) {
        if (source == null || source.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> sanitized = new LinkedHashMap<>();
        source.forEach((key, value) -> {
            if (key != null && !isSensitive(key)) {
                sanitized.put(key, sanitizeValue(value));
            }
        });
        return Collections.unmodifiableMap(sanitized);
    }

    private String canonicalJson(Map<String, Object> value) throws JsonProcessingException {
        return objectMapper.writer()
                .with(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                .writeValueAsString(value == null ? Map.of() : value);
    }

    private Object sanitizeValue(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> nested = new LinkedHashMap<>();
            map.forEach((key, nestedValue) -> {
                String field = String.valueOf(key);
                if (!isSensitive(field)) {
                    nested.put(field, sanitizeValue(nestedValue));
                }
            });
            return nested;
        }
        if (value instanceof Iterable<?> iterable) {
            List<Object> values = new ArrayList<>();
            iterable.forEach(item -> values.add(sanitizeValue(item)));
            return values;
        }
        if (value == null || value instanceof String || value instanceof Number || value instanceof Boolean) {
            return value;
        }
        return null;
    }

    private boolean isSensitive(String field) {
        String normalized = field.toLowerCase(Locale.ROOT)
                .replace("_", "")
                .replace("-", "");
        return SENSITIVE_FIELDS.contains(normalized);
    }

    private String resourceType(AssistantActionType type) {
        return switch (type) {
            case CREATE_ORDER -> "MERCHANT";
            case SUBMIT_REFUND_REQUEST, SUBMIT_AFTER_SALE_REQUEST -> "ORDER";
            case ADD_TO_CART, UPDATE_CART, REMOVE_CART -> "DISH";
        };
    }

    private String resourceId(AssistantActionType type, Map<String, Object> summary) {
        String field = switch (type) {
            case CREATE_ORDER -> "merchantId";
            case SUBMIT_REFUND_REQUEST, SUBMIT_AFTER_SALE_REQUEST -> "orderId";
            case ADD_TO_CART, UPDATE_CART, REMOVE_CART -> "dishId";
        };
        Object value = summary.get(field);
        return value == null ? null : value.toString();
    }

    private String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hash = new StringBuilder(digest.length * 2);
            for (byte item : digest) {
                hash.append(String.format("%02x", item));
            }
            return hash.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }

    private LocalDateTime toLocalDateTime(Instant instant) {
        return instant == null ? null : LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private Instant toInstant(LocalDateTime dateTime) {
        return dateTime == null ? null : dateTime.toInstant(ZoneOffset.UTC);
    }

    private BusinessException unavailable(Exception cause) {
        return new BusinessException(503, "助手动作审计暂时不可用");
    }
}
