package com.foodorder.aichat.assistant.tool;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
public class ToolRegistry {
    private final Map<String, AssistantTool<?>> tools;

    public ToolRegistry(List<AssistantTool<?>> registeredTools) {
        Map<String, AssistantTool<?>> byName = new LinkedHashMap<>();
        for (AssistantTool<?> tool : registeredTools) {
            if (byName.putIfAbsent(tool.name(), tool) != null) {
                throw new IllegalStateException("Duplicate assistant tool: " + tool.name());
            }
        }
        this.tools = Map.copyOf(byName);
    }

    public List<AssistantTool<?>> allowedTools(String role) {
        return tools.values().stream()
                .filter(tool -> tool.allowedRoles().contains(role))
                .toList();
    }

    public Optional<AssistantTool<?>> find(String name) {
        return Optional.ofNullable(tools.get(name));
    }
}
