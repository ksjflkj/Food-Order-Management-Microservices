package com.foodorder.aichat.assistant.tool.copilot;

import java.time.LocalDateTime;
import java.util.List;

public record AdminWorkQueueResult(
        String kind,
        String title,
        LocalDateTime queriedAt,
        List<String> sources,
        List<CopilotInsightResult.Metric> metrics,
        List<CopilotInsightResult.Item> items,
        List<CopilotInsightResult.Draft> drafts,
        CopilotInsightResult.Navigation navigation,
        String boundaryNotice,
        List<PartialFailure> partialFailures
) {
    public AdminWorkQueueResult {
        sources = sources == null ? List.of() : List.copyOf(sources);
        metrics = metrics == null ? List.of() : List.copyOf(metrics);
        items = items == null ? List.of() : List.copyOf(items);
        drafts = drafts == null ? List.of() : List.copyOf(drafts);
        partialFailures = partialFailures == null ? List.of() : List.copyOf(partialFailures);
    }

    public record PartialFailure(String module, String label, String message) {}
}
