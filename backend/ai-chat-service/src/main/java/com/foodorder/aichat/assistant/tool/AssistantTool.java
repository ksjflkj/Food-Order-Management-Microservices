package com.foodorder.aichat.assistant.tool;

import java.util.Set;

public interface AssistantTool<I> {
    String name();

    String description();

    Class<I> inputType();

    Set<String> allowedRoles();

    ActionResult execute(I request, AssistantRequestContext context);
}
