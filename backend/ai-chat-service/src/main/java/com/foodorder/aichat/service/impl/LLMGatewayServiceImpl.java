package com.foodorder.aichat.service.impl;

import com.foodorder.aichat.config.AiStreamProperties;
import com.foodorder.aichat.resilience.AiProviderSyncCallExecutor;
import com.foodorder.aichat.resilience.AiProviderMetrics;
import com.foodorder.aichat.service.LLMGatewayService;
import com.foodorder.aichat.vo.ChatMessageVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientAttributes;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.model.MessageAggregator;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

@Slf4j
public class LLMGatewayServiceImpl implements LLMGatewayService {
    private static final String CHAT_FALLBACK = "抱歉，AI 服务暂时不可用，请稍后重试。如有紧急问题请联系人工客服。";
    private static final String STREAM_FALLBACK = "抱歉，AI 服务暂时不可用，请稍后重试。";
    private static final int MAX_TOOL_ROUNDS = 3;
    private static final Duration TOOL_ROUND_TIMEOUT = Duration.ofSeconds(8);

    private final ChatClient chatClient;
    private final ToolCallingManager toolCallingManager;
    private final AiProviderSyncCallExecutor syncCallExecutor;
    private final AiProviderMetrics providerMetrics;
    private final Duration streamIdleTimeout;
    private final Duration streamMaxDuration;

    public LLMGatewayServiceImpl(ChatClient chatClient) {
        this(chatClient, ToolCallingManager.builder().build(), defaultStreamProperties(),
                AiProviderSyncCallExecutor.direct(Duration.ofSeconds(25)), AiProviderMetrics.noop());
    }

    public LLMGatewayServiceImpl(ChatClient chatClient, AiStreamProperties streamProperties) {
        this(chatClient, ToolCallingManager.builder().build(), streamProperties,
                AiProviderSyncCallExecutor.direct(Duration.ofSeconds(25)), AiProviderMetrics.noop());
    }

    LLMGatewayServiceImpl(ChatClient chatClient, ToolCallingManager toolCallingManager) {
        this(chatClient, toolCallingManager, defaultStreamProperties(),
                AiProviderSyncCallExecutor.direct(Duration.ofSeconds(25)), AiProviderMetrics.noop());
    }

    public LLMGatewayServiceImpl(
            ChatClient chatClient,
            AiProviderSyncCallExecutor syncCallExecutor,
            AiStreamProperties streamProperties
    ) {
        this(chatClient, syncCallExecutor, streamProperties, AiProviderMetrics.noop());
    }

    public LLMGatewayServiceImpl(
            ChatClient chatClient,
            AiProviderSyncCallExecutor syncCallExecutor,
            AiStreamProperties streamProperties,
            AiProviderMetrics providerMetrics
    ) {
        this(chatClient, ToolCallingManager.builder().build(), streamProperties, syncCallExecutor,
                providerMetrics);
    }

    LLMGatewayServiceImpl(
            ChatClient chatClient,
            ToolCallingManager toolCallingManager,
            AiStreamProperties streamProperties
    ) {
        this(chatClient, toolCallingManager, streamProperties,
                AiProviderSyncCallExecutor.direct(Duration.ofSeconds(25)), AiProviderMetrics.noop());
    }

    LLMGatewayServiceImpl(
            ChatClient chatClient,
            ToolCallingManager toolCallingManager,
            AiStreamProperties streamProperties,
            AiProviderSyncCallExecutor syncCallExecutor
    ) {
        this(chatClient, toolCallingManager, streamProperties, syncCallExecutor, AiProviderMetrics.noop());
    }

    LLMGatewayServiceImpl(
            ChatClient chatClient,
            ToolCallingManager toolCallingManager,
            AiStreamProperties streamProperties,
            AiProviderSyncCallExecutor syncCallExecutor,
            AiProviderMetrics providerMetrics
    ) {
        streamProperties.validate();
        this.chatClient = chatClient;
        this.toolCallingManager = toolCallingManager;
        this.syncCallExecutor = syncCallExecutor;
        this.providerMetrics = providerMetrics;
        this.streamIdleTimeout = streamProperties.getIdleTimeout();
        this.streamMaxDuration = streamProperties.getMaxDuration();
    }

    @Override
    public String chat(String systemPrompt, List<ChatMessageVO> messages) {
        Prompt prompt;
        try {
            prompt = buildPrompt(systemPrompt, messages);
        } catch (Exception constructionFailure) {
            providerMetrics.recordFallback(
                    AiProviderMetrics.Operation.CHAT, AiProviderMetrics.Reason.CONSTRUCTION_ERROR);
            log.error("大模型同步调用请求构造失败", constructionFailure);
            return CHAT_FALLBACK;
        }
        try {
            return executeSync(() -> chatClient.prompt(prompt).call().content(),
                    AiProviderMetrics.Operation.CHAT, "大模型同步调用");
        } catch (Exception e) {
            recordProviderErrorUnlessCancelled(AiProviderMetrics.Operation.CHAT, e);
            log.error("大模型同步调用失败", e);
            return CHAT_FALLBACK;
        }
    }

    @Override
    public String chatWithTools(
            String systemPrompt,
            List<ChatMessageVO> messages,
            List<ToolCallback> toolCallbacks
    ) {
        Prompt prompt;
        try {
            prompt = buildPrompt(systemPrompt, messages);
        } catch (Exception constructionFailure) {
            providerMetrics.recordFallback(
                    AiProviderMetrics.Operation.CHAT_WITH_TOOLS, AiProviderMetrics.Reason.CONSTRUCTION_ERROR);
            log.error("大模型工具调用请求构造失败", constructionFailure);
            return CHAT_FALLBACK;
        }
        try {
            return executeSync(() -> {
                ChatClient.ChatClientRequestSpec request = chatClient.prompt(prompt);
                if (toolCallbacks != null && !toolCallbacks.isEmpty()) {
                    request = request.tools(toolCallbacks);
                }
                return request.call().content();
            }, AiProviderMetrics.Operation.CHAT_WITH_TOOLS, "大模型工具调用");
        } catch (Exception e) {
            recordProviderErrorUnlessCancelled(AiProviderMetrics.Operation.CHAT_WITH_TOOLS, e);
            log.error("大模型工具调用失败", e);
            return CHAT_FALLBACK;
        }
    }

    @Override
    public Flux<String> chatStream(String systemPrompt, List<ChatMessageVO> messages) {
        try {
            Flux<String> source = chatClient.prompt(buildPrompt(systemPrompt, messages))
                    .stream()
                    .content();
            return guardStream(source, AiProviderMetrics.Operation.STREAM);
        } catch (Exception e) {
            providerMetrics.recordFallback(
                    AiProviderMetrics.Operation.STREAM, AiProviderMetrics.Reason.CONSTRUCTION_ERROR);
            log.error("大模型流式调用失败", e);
            return Flux.just(STREAM_FALLBACK);
        }
    }

    @Override
    public Flux<String> chatStreamWithTools(
            String systemPrompt,
            List<ChatMessageVO> messages,
            List<ToolCallback> toolCallbacks
    ) {
        try {
            if (toolCallbacks == null || toolCallbacks.isEmpty()) {
                return chatStream(systemPrompt, messages);
            }
            Prompt prompt = buildToolPrompt(systemPrompt, messages, toolCallbacks);
            return guardStream(streamToolRound(prompt, 0), AiProviderMetrics.Operation.STREAM_WITH_TOOLS);
        } catch (Exception e) {
            providerMetrics.recordFallback(
                    AiProviderMetrics.Operation.STREAM_WITH_TOOLS, AiProviderMetrics.Reason.CONSTRUCTION_ERROR);
            log.error("大模型工具流式调用失败", e);
            return Flux.just(STREAM_FALLBACK);
        }
    }

    private Flux<String> streamToolRound(Prompt prompt, int completedToolRounds) {
        return Flux.defer(() -> {
            AtomicReference<ChatResponse> aggregatedResponse = new AtomicReference<>();
            List<AssistantMessage.ToolCall> toolCalls = new ArrayList<>();
            ChatClient.ChatClientRequestSpec request = chatClient.prompt(prompt)
                    .advisors(advisors -> advisors.param(
                            ChatClientAttributes.TOOL_CALLING_ADVISOR_AUTO_REGISTER.getKey(), false));
            Flux<ChatResponse> source = request
                    .stream()
                    .chatResponse()
                    .doOnNext(response -> collectToolCalls(response, toolCalls));
            Flux<ChatResponse> responses = new MessageAggregator().aggregate(
                    source,
                    response -> aggregatedResponse.set(withToolCalls(response, toolCalls))
            );
            Flux<String> content = responses
                    .map(this::responseContent)
                    .filter(StringUtils::hasLength);
            return content.concatWith(Flux.defer(() -> continueAfterRound(
                    prompt, aggregatedResponse.get(), completedToolRounds
            )));
        });
    }

    private Flux<String> continueAfterRound(
            Prompt prompt,
            ChatResponse response,
            int completedToolRounds
    ) {
        if (response == null || !response.hasToolCalls()) {
            return Flux.empty();
        }
        if (completedToolRounds >= MAX_TOOL_ROUNDS) {
            providerMetrics.recordFallback(
                    AiProviderMetrics.Operation.STREAM_WITH_TOOLS, AiProviderMetrics.Reason.TOOL_ROUND_LIMIT);
            log.warn("大模型工具调用达到最大轮次，改为无工具最终总结 completedToolRounds={} maxToolRounds={}",
                    completedToolRounds, MAX_TOOL_ROUNDS);
            return chatClient.prompt(new Prompt(prompt.getInstructions()))
                    .stream()
                    .content()
                    .filter(StringUtils::hasLength);
        }
        return Mono.fromCallable(() -> toolCallingManager.executeToolCalls(prompt, response))
                .subscribeOn(Schedulers.boundedElastic())
                .timeout(TOOL_ROUND_TIMEOUT, Mono.error(new ToolRoundTimeoutException()))
                .flatMapMany(result -> continueAfterTools(prompt, result, completedToolRounds + 1));
    }

    private Flux<String> continueAfterTools(
            Prompt prompt,
            ToolExecutionResult result,
            int completedToolRounds
    ) {
        if (result.returnDirect()) {
            return Flux.fromIterable(ToolExecutionResult.buildGenerations(result))
                    .map(generation -> generation.getOutput().getText())
                    .filter(StringUtils::hasLength);
        }
        Prompt nextPrompt = new Prompt(result.conversationHistory(), prompt.getOptions());
        return streamToolRound(nextPrompt, completedToolRounds);
    }

    /** The idle timeout resets per chunk; the absolute deadline wraps all recursive tool rounds. */
    private Flux<String> guardStream(Flux<String> source, AiProviderMetrics.Operation operation) {
        return enforceMaxDuration(
                source.timeout(streamIdleTimeout, Flux.error(new StreamIdleTimeoutException()))
        ).onErrorResume(error -> {
            AiProviderMetrics.Reason reason = streamFallbackReason(error);
            if (reason == null) {
                return Flux.error(error);
            }
            providerMetrics.recordFallback(operation, reason);
            log.error("大模型流式调用异常 operation={} reason={}", operation, reason, error);
            return Flux.just(STREAM_FALLBACK);
        });
    }

    private String executeSync(
            java.util.concurrent.Callable<String> invocation,
            AiProviderMetrics.Operation metricOperation,
            String operation
    )
            throws Exception {
        try {
            return syncCallExecutor.execute(invocation);
        } catch (TimeoutException timeout) {
            providerMetrics.recordFallback(metricOperation, AiProviderMetrics.Reason.EXECUTOR_TIMEOUT);
            log.error("{}超过总 deadline={}ms，已请求取消底层调用", operation,
                    syncCallExecutor.getDeadline().toMillis(), timeout);
            return CHAT_FALLBACK;
        } catch (RejectedExecutionException rejected) {
            providerMetrics.recordFallback(metricOperation, AiProviderMetrics.Reason.EXECUTOR_REJECTED);
            log.warn("{}因同步执行器过载被拒绝，deadline={}ms", operation,
                    syncCallExecutor.getDeadline().toMillis());
            return CHAT_FALLBACK;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw interrupted;
        }
    }

    private Flux<String> enforceMaxDuration(Flux<String> source) {
        return Flux.defer(() -> {
            AtomicBoolean deadlineReached = new AtomicBoolean();
            Mono<Long> deadline = Mono.delay(streamMaxDuration)
                    .doOnNext(ignored -> deadlineReached.set(true));
            return source.takeUntilOther(deadline)
                    .concatWith(Flux.defer(() -> deadlineReached.get()
                            ? Flux.error(new StreamMaxDurationException())
                            : Flux.empty()));
        });
    }

    private void recordProviderErrorUnlessCancelled(
            AiProviderMetrics.Operation operation,
            Throwable error
    ) {
        if (isCancellation(error)) {
            return;
        }
        if (findCause(error, TimeoutException.class) != null) {
            providerMetrics.recordFallback(operation, AiProviderMetrics.Reason.PROVIDER_TIMEOUT);
        } else {
            providerMetrics.recordFallback(operation, AiProviderMetrics.Reason.PROVIDER_ERROR);
        }
    }

    private AiProviderMetrics.Reason streamFallbackReason(Throwable error) {
        if (isCancellation(error)) {
            return null;
        }
        if (findCause(error, StreamIdleTimeoutException.class) != null) {
            return AiProviderMetrics.Reason.STREAM_IDLE_TIMEOUT;
        }
        if (findCause(error, StreamMaxDurationException.class) != null) {
            return AiProviderMetrics.Reason.STREAM_MAX_DURATION;
        }
        if (findCause(error, ToolRoundTimeoutException.class) != null) {
            return AiProviderMetrics.Reason.TOOL_ROUND_TIMEOUT;
        }
        if (findCause(error, TimeoutException.class) != null) {
            return AiProviderMetrics.Reason.PROVIDER_TIMEOUT;
        }
        return AiProviderMetrics.Reason.PROVIDER_ERROR;
    }

    private <T extends Throwable> T findCause(Throwable error, Class<T> type) {
        Throwable current = error;
        int depth = 0;
        while (current != null && depth++ < 8) {
            if (type.isInstance(current)) {
                return type.cast(current);
            }
            current = current.getCause();
        }
        return null;
    }

    private boolean isCancellation(Throwable error) {
        Throwable current = error;
        int depth = 0;
        while (current != null && depth++ < 8) {
            if (current instanceof CancellationException || current instanceof InterruptedException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private static final class StreamIdleTimeoutException extends TimeoutException {
        private StreamIdleTimeoutException() {
            super("AI stream idle timeout exceeded");
        }
    }

    private static final class StreamMaxDurationException extends TimeoutException {
        private StreamMaxDurationException() {
            super("AI stream maximum duration exceeded");
        }
    }

    private static final class ToolRoundTimeoutException extends TimeoutException {
        private ToolRoundTimeoutException() {
            super("AI tool round timeout exceeded");
        }
    }

    private static AiStreamProperties defaultStreamProperties() {
        AiStreamProperties properties = new AiStreamProperties();
        properties.validate();
        return properties;
    }

    private void collectToolCalls(
            ChatResponse response,
            List<AssistantMessage.ToolCall> toolCalls
    ) {
        if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
            return;
        }
        toolCalls.addAll(response.getResult().getOutput().getToolCalls());
    }

    private ChatResponse withToolCalls(
            ChatResponse response,
            List<AssistantMessage.ToolCall> toolCalls
    ) {
        if (response == null || toolCalls.isEmpty()
                || response.getResult() == null || response.getResult().getOutput() == null) {
            return response;
        }
        Generation generation = response.getResult();
        AssistantMessage output = generation.getOutput();
        AssistantMessage outputWithTools = AssistantMessage.builder()
                .content(output.getText())
                .properties(output.getMetadata())
                .toolCalls(List.copyOf(toolCalls))
                .media(output.getMedia())
                .build();
        return new ChatResponse(
                List.of(new Generation(outputWithTools, generation.getMetadata())),
                response.getMetadata()
        );
    }

    private String responseContent(ChatResponse response) {
        if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
            return "";
        }
        String content = response.getResult().getOutput().getText();
        return content == null ? "" : content;
    }

    private Prompt buildToolPrompt(
            String systemPrompt,
            List<ChatMessageVO> messages,
            List<ToolCallback> toolCallbacks
    ) {
        ToolCallingChatOptions options = ToolCallingChatOptions.builder()
                .toolCallbacks(List.copyOf(toolCallbacks))
                .build();
        return new Prompt(buildPrompt(systemPrompt, messages).getInstructions(), options);
    }

    Prompt buildPrompt(String systemPrompt, List<ChatMessageVO> messages) {
        List<Message> aiMessages = new ArrayList<>();
        aiMessages.add(new SystemMessage(systemPrompt));
        for (ChatMessageVO message : messages) {
            if ("user".equals(message.getRole())) {
                aiMessages.add(new UserMessage(message.getContent()));
            } else if ("assistant".equals(message.getRole())) {
                aiMessages.add(new AssistantMessage(message.getContent()));
            }
        }
        return new Prompt(aiMessages);
    }
}
