package com.foodorder.aichat.assistant.tool;

import java.util.ArrayList;
import java.util.List;

public class ToolExecutionCollector {
    private final List<ActionResult> results = new ArrayList<>();

    public void add(ActionResult result) {
        results.add(result);
    }

    public List<ActionResult> results() {
        return List.copyOf(results);
    }
}
