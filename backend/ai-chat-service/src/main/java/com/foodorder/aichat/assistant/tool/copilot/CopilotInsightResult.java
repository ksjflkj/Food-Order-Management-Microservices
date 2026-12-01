package com.foodorder.aichat.assistant.tool.copilot;

import java.time.LocalDateTime;
import java.util.List;

public record CopilotInsightResult(
        String kind,
        String title,
        LocalDateTime queriedAt,
        List<String> sources,
        List<Metric> metrics,
        List<Item> items,
        List<Draft> drafts,
        Navigation navigation,
        String boundaryNotice
) {
    public CopilotInsightResult {
        sources = sources == null ? List.of() : List.copyOf(sources);
        metrics = metrics == null ? List.of() : List.copyOf(metrics);
        items = items == null ? List.of() : List.copyOf(items);
        drafts = drafts == null ? List.of() : List.copyOf(drafts);
    }

    public record Metric(String label, String value, String tone) {
    }

    public record Item(
            String id,
            String title,
            String description,
            String badge,
            String path
    ) {
    }

    public record Draft(String id, String label, String content) {
    }

    public record Navigation(String label, String path) {
    }
}
