package com.foodorder.aichat.config;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.ConfigurationProperties;
import java.net.URI;
import java.time.Duration;
import java.util.Set;

@ConfigurationProperties(prefix = "ai.engine.pilot")
public class PythonAiEngineProperties {
    private String url;
    private Set<Long> userIds = Set.of();
    private int readTimeoutMs = 22000;
    private ProposalStage proposalStage = ProposalStage.NONE;
    private boolean streamEnabled;

    public boolean isStreamEnabled() { return streamEnabled; }
    public void setStreamEnabled(boolean value) { streamEnabled = value; }

    // 一次只开放一个阶段，不能用多个布尔值同时放开整套提案工具。
    public enum ProposalStage {
        NONE(null, null),
        CART("add_to_cart", com.foodorder.aichat.assistant.action.AssistantActionType.ADD_TO_CART),
        ORDER("create_order", com.foodorder.aichat.assistant.action.AssistantActionType.CREATE_ORDER),
        AFTER_SALE("submit_after_sale_request", com.foodorder.aichat.assistant.action.AssistantActionType.SUBMIT_AFTER_SALE_REQUEST);

        private final String tool;
        private final com.foodorder.aichat.assistant.action.AssistantActionType actionType;
        ProposalStage(String tool, com.foodorder.aichat.assistant.action.AssistantActionType actionType) {
            this.tool = tool; this.actionType = actionType;
        }
        public String tool() { return tool; }
        public com.foodorder.aichat.assistant.action.AssistantActionType actionType() { return actionType; }
    }

    public ProposalStage getProposalStage() { return proposalStage; }
    public void setProposalStage(ProposalStage value) { this.proposalStage = java.util.Objects.requireNonNull(value); }

    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
    public Set<Long> getUserIds() { return userIds; }
    public void setUserIds(Set<Long> userIds) { this.userIds = Set.copyOf(userIds); }
    public int getReadTimeoutMs() { return readTimeoutMs; }
    public void setReadTimeoutMs(int readTimeoutMs) { this.readTimeoutMs = readTimeoutMs; }

    @PostConstruct
    public void validate() {
        URI target;
        try { target = URI.create(url == null ? "" : url); }
        catch (IllegalArgumentException ex) { throw new IllegalStateException("Invalid Python AI engine URL"); }
        if ((!"http".equals(target.getScheme()) && !"https".equals(target.getScheme())) || target.getHost() == null
                || target.getUserInfo() != null || target.getQuery() != null || target.getFragment() != null
                || !(target.getPath().isEmpty() || "/".equals(target.getPath()))) {
            throw new IllegalStateException("Python AI engine requires a fixed HTTP(S) origin without credentials");
        }
        if (readTimeoutMs <= 0 || readTimeoutMs > Duration.ofSeconds(25).toMillis()
                || userIds.stream().anyMatch(id -> id == null || id <= 0)) {
            throw new IllegalStateException("Invalid Python AI engine timeout or account allowlist");
        }
    }
}
