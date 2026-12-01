package com.foodorder.aichat.service.impl;

import com.foodorder.aichat.resilience.AiProviderMetrics;
import com.foodorder.aichat.service.LLMGatewayService;
import com.foodorder.aichat.vo.ChatMessageVO;
import org.springframework.ai.tool.ToolCallback;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Objects;

public class FallbackLLMGatewayService implements LLMGatewayService {
    static final String CHAT_FALLBACK = "抱歉，AI 服务暂时不可用，请稍后重试。如有紧急问题请联系人工客服。";
    static final String STREAM_FALLBACK = "抱歉，AI 服务暂时不可用，请稍后重试。";
    private final AiProviderMetrics providerMetrics;

    public FallbackLLMGatewayService() {
        this(AiProviderMetrics.noop());
    }

    public FallbackLLMGatewayService(AiProviderMetrics providerMetrics) {
        this.providerMetrics = Objects.requireNonNull(providerMetrics, "providerMetrics");
    }

    @Override
    public String chat(String systemPrompt, List<ChatMessageVO> messages) {
        recordUnavailable(AiProviderMetrics.Operation.CHAT);
        return CHAT_FALLBACK;
    }

    @Override
    public String chatWithTools(
            String systemPrompt,
            List<ChatMessageVO> messages,
            List<ToolCallback> toolCallbacks
    ) {
        recordUnavailable(AiProviderMetrics.Operation.CHAT_WITH_TOOLS);
        return CHAT_FALLBACK;
    }

    @Override
    public Flux<String> chatStream(String systemPrompt, List<ChatMessageVO> messages) {
        return unavailableStream(AiProviderMetrics.Operation.STREAM);
    }

    @Override
    public Flux<String> chatStreamWithTools(
            String systemPrompt,
            List<ChatMessageVO> messages,
            List<ToolCallback> toolCallbacks
    ) {
        return unavailableStream(AiProviderMetrics.Operation.STREAM_WITH_TOOLS);
    }

    private Flux<String> unavailableStream(AiProviderMetrics.Operation operation) {
        return Flux.defer(() -> {
            recordUnavailable(operation);
            return Flux.just(STREAM_FALLBACK);
        });
    }

    private void recordUnavailable(AiProviderMetrics.Operation operation) {
        providerMetrics.recordFallback(operation, AiProviderMetrics.Reason.PROVIDER_UNAVAILABLE);
    }
}
