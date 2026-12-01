package com.foodorder.aichat.assistant.tool;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.constant.AssistantBusinessErrorCode;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.function.FunctionToolCallback;
import org.springframework.ai.tool.metadata.ToolMetadata;
import org.springframework.ai.util.json.JsonParser;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Slf4j
public class ToolExecutor {

    private final ToolRegistry registry;
    private final Validator validator;
    private final ObjectMapper objectMapper;
    private final ObjectMapper strictObjectMapper;

    public ToolExecutor(ToolRegistry registry, Validator validator, ObjectMapper objectMapper) {
        this.registry = registry;
        this.validator = validator;
        this.objectMapper = objectMapper;
        this.strictObjectMapper = objectMapper.copy()
                .enable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .disable(com.fasterxml.jackson.databind.DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                .disable(com.fasterxml.jackson.databind.MapperFeature.ALLOW_COERCION_OF_SCALARS);
    }

    public List<ToolCallback> callbacks(
            AssistantRequestContext context,
            ToolExecutionCollector collector
    ) {
        return registry.allowedTools(context.role()).stream()
                .map(tool -> callback(tool, context, collector))
                .toList();
    }

    public List<ToolDefinition> definitions(AssistantRequestContext context, Set<String> names) {
        ToolExecutionCollector collector = new ToolExecutionCollector();
        return registry.allowedTools(context.role()).stream()
                .filter(tool -> names.contains(tool.name()))
                .map(tool -> callback(tool, context, collector).getToolDefinition())
                .sorted(java.util.Comparator.comparing(ToolDefinition::name))
                .toList();
    }

    public void validateSuggestion(String name, JsonNode arguments, AssistantRequestContext context) {
        AssistantTool<?> tool = registry.find(name).orElseThrow(() -> new BusinessException(502, "AI 工具建议不合法"));
        if (!tool.allowedRoles().contains(context.role())) { throw new BusinessException(403, "当前角色无权使用该查询"); }
        if (arguments == null || !arguments.isObject()) { throw new BusinessException(502, "AI 工具参数不合法"); }
        var fields = new LinkedHashSet<String>();
        arguments.fieldNames().forEachRemaining(fields::add);
        if (!allowedFields(tool).containsAll(fields)) { throw new BusinessException(502, "AI 工具参数不合法"); }
        try {
            // 跨语言入参不得把字符串/浮点数悄悄强转成业务 ID。
            Object input = strictObjectMapper.treeToValue(arguments, tool.inputType());
            if (!validator.validate(input).isEmpty()) { throw new IllegalArgumentException(); }
        } catch (Exception ex) { throw new BusinessException(502, "AI 工具参数不合法"); }
    }

    public ActionResult execute(
            String toolName,
            Map<String, Object> toolInput,
            AssistantRequestContext context,
            ToolExecutionCollector collector
    ) {
        AssistantTool<?> tool = registry.find(toolName).orElse(null);
        if (tool == null) {
            ActionResult result = ActionResult.failure(
                    toolName, "TOOL_UNAVAILABLE", "该快捷功能当前未开启"
            );
            collector.add(result);
            return result;
        }
        if (!tool.allowedRoles().contains(context.role())) {
            throw new BusinessException(403, "当前角色无权使用该快捷查询");
        }
        return executeMapped(tool, toolInput == null ? Map.of() : new LinkedHashMap<>(toolInput), context, collector);
    }

    private <I> ToolCallback callback(
            AssistantTool<I> tool,
            AssistantRequestContext context,
            ToolExecutionCollector collector
    ) {
        Function<I, ActionResult> function = input -> execute(tool, input, context, collector);
        ToolCallback delegate = FunctionToolCallback.builder(tool.name(), function)
                .description(tool.description())
                .inputType(tool.inputType())
                .build();
        return rejectUnknownFields(delegate, tool, context, collector);
    }

    private ToolCallback rejectUnknownFields(
            ToolCallback delegate,
            AssistantTool<?> tool,
            AssistantRequestContext context,
            ToolExecutionCollector collector
    ) {
        Set<String> allowedFields = allowedFields(tool);
        ToolDefinition definition = inputDefinition(delegate.getToolDefinition(), tool);
        return new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return definition;
            }

            @Override
            public ToolMetadata getToolMetadata() {
                return delegate.getToolMetadata();
            }

            @Override
            public String call(String toolInput) {
                return call(toolInput, null);
            }

            @Override
            public String call(String toolInput, ToolContext toolContext) {
                InputFieldCheck fieldCheck = inspectInputFields(toolInput, allowedFields);
                if (!fieldCheck.valid()) {
                    ActionResult result = ActionResult.failure(
                            tool.name(), "INVALID_ARGUMENTS", fieldCheck.message(allowedFields)
                    );
                    collector.add(result);
                    log.info(
                            "assistant_tool_rejected requestId={} toolName={} userId={} role={} resultCode={} rejectedFieldNames={}",
                            context.requestId(), tool.name(), context.userId(), context.role(), result.code(),
                            fieldCheck.unknownFields()
                    );
                    return JsonParser.toJson(result);
                }
                return delegate.call(toolInput, toolContext);
            }
        };
    }

    private ToolDefinition inputDefinition(ToolDefinition generated, AssistantTool<?> tool) {
        try {
            ObjectNode schema = objectMapper.readValue(generated.inputSchema(), ObjectNode.class);
            // Keep the model contract aligned with the server's strict field check,
            // including empty DTOs, across Spring AI schema generator versions.
            schema.put("additionalProperties", false);
            for (var property : objectMapper.getDeserializationConfig()
                    .introspect(objectMapper.constructType(tool.inputType())).findProperties()) {
                if (property.couldDeserialize() && property.getPrimaryType().hasRawClass(LocalDateTime.class)
                        && schema.path("properties").path(property.getName()) instanceof ObjectNode field
                        && "string".equals(field.path("type").asText())) {
                    field.put("format", "date-time");
                }
            }
            return ToolDefinition.builder()
                    .name(generated.name())
                    .description(generated.description())
                    .inputSchema(objectMapper.writeValueAsString(schema))
                    .build();
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Cannot build input schema for tool " + tool.name(), ex);
        }
    }

    private InputFieldCheck inspectInputFields(String toolInput, Set<String> allowedFields) {
        try {
            JsonNode input = objectMapper.readTree(toolInput);
            if (input == null || !input.isObject()) {
                return new InputFieldCheck(false, Set.of());
            }
            Set<String> unknownFields = new LinkedHashSet<>();
            Iterator<String> fieldNames = input.fieldNames();
            while (fieldNames.hasNext()) {
                String fieldName = fieldNames.next();
                if (!allowedFields.contains(fieldName)) {
                    unknownFields.add(fieldName);
                }
            }
            return new InputFieldCheck(true, Set.copyOf(unknownFields));
        } catch (JsonProcessingException ex) {
            return new InputFieldCheck(false, Set.of());
        }
    }

    private <I> ActionResult executeMapped(
            AssistantTool<I> tool,
            Map<String, Object> toolInput,
            AssistantRequestContext context,
            ToolExecutionCollector collector
    ) {
        Set<String> allowedFields = allowedFields(tool);
        Set<String> unknownFields = toolInput.keySet().stream()
                .filter(field -> !allowedFields.contains(field))
                .collect(Collectors.toUnmodifiableSet());
        if (!unknownFields.isEmpty()) {
            ActionResult result = ActionResult.failure(
                    tool.name(), "INVALID_ARGUMENTS",
                    new InputFieldCheck(true, unknownFields).message(allowedFields)
            );
            collector.add(result);
            return result;
        }
        try {
            I input = objectMapper.convertValue(toolInput, tool.inputType());
            return execute(tool, input, context, collector);
        } catch (IllegalArgumentException ex) {
            ActionResult result = ActionResult.failure(
                    tool.name(), "INVALID_ARGUMENTS", "快捷查询参数不符合要求"
            );
            collector.add(result);
            return result;
        }
    }

    private Set<String> allowedFields(AssistantTool<?> tool) {
        return objectMapper.getDeserializationConfig()
                .introspect(objectMapper.constructType(tool.inputType()))
                .findProperties()
                .stream()
                .filter(property -> property.couldDeserialize())
                .map(property -> property.getName())
                .collect(Collectors.toUnmodifiableSet());
    }

    private <I> ActionResult execute(
            AssistantTool<I> tool,
            I input,
            AssistantRequestContext context,
            ToolExecutionCollector collector
    ) {
        long startedAt = System.nanoTime();
        ActionResult result;
        Set<ConstraintViolation<I>> violations = validator.validate(input);
        if (!violations.isEmpty()) {
            result = ActionResult.failure(tool.name(), "INVALID_ARGUMENTS", validationMessage(violations));
        } else {
            result = executeSafely(tool, input, context);
        }
        collector.add(result);
        long durationMs = (System.nanoTime() - startedAt) / 1_000_000;
        log.info(
                "assistant_tool_completed requestId={} toolName={} userId={} role={} durationMs={} resultCode={} success={}",
                context.requestId(), tool.name(), context.userId(), context.role(),
                durationMs, result.code(), result.success()
        );
        return result;
    }

    private <I> ActionResult executeSafely(
            AssistantTool<I> tool,
            I input,
            AssistantRequestContext context
    ) {
        try {
            return tool.execute(input, context);
        } catch (BusinessException ex) {
            String code = AssistantBusinessErrorCode.fromCode(ex.getCode())
                    .map(Enum::name)
                    .orElseGet(() -> standardErrorCode(ex.getCode()));
            return ActionResult.failure(tool.name(), code, ex.getMessage());
        } catch (RuntimeException ex) {
            log.warn(
                    "assistant_tool_failed requestId={} toolName={} userId={} role={} errorType={}",
                    context.requestId(), tool.name(), context.userId(), context.role(),
                    ex.getClass().getSimpleName()
            );
            return ActionResult.failure(tool.name(), "TOOL_UNAVAILABLE", "查询暂时失败，请稍后重试");
        }
    }

    private String standardErrorCode(int statusCode) {
        if (statusCode == 400) {
            return "INVALID_ARGUMENTS";
        }
        if (statusCode == 401 || statusCode == 403) {
            return "FORBIDDEN";
        }
        if (statusCode == 404) {
            return "NOT_FOUND";
        }
        if (statusCode >= 500) {
            return "TOOL_UNAVAILABLE";
        }
        return "BUSINESS_ERROR";
    }

    private String validationMessage(Set<? extends ConstraintViolation<?>> violations) {
        String constraints = violations.stream()
                .map(violation -> violation.getPropertyPath() + " 违反 "
                        + violation.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName()
                        + constraintAttributes(violation))
                .sorted()
                .collect(Collectors.joining("；"));
        return "工具参数不符合要求：" + constraints;
    }

    private String constraintAttributes(ConstraintViolation<?> violation) {
        String attributes = violation.getConstraintDescriptor().getAttributes().entrySet().stream()
                .filter(entry -> !Set.of("groups", "message", "payload").contains(entry.getKey()))
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .collect(Collectors.joining(", "));
        return attributes.isEmpty() ? " 约束" : "(" + attributes + ") 约束";
    }

    private record InputFieldCheck(boolean objectInput, Set<String> unknownFields) {
        private boolean valid() {
            return objectInput && unknownFields.isEmpty();
        }

        private String message(Set<String> allowedFields) {
            String allowed = allowedFields.stream().sorted().collect(Collectors.joining(", "));
            if (!objectInput) {
                return "工具参数必须是 JSON 对象；仅允许字段：" + allowed;
            }
            String rejected = unknownFields.stream().sorted().collect(Collectors.joining(", "));
            return "工具参数包含不支持的字段：" + rejected + "；仅允许字段：" + allowed;
        }
    }
}
