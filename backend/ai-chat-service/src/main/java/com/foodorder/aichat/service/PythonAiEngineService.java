package com.foodorder.aichat.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.ToolExecutionCollector;
import com.foodorder.aichat.assistant.tool.ToolExecutor;
import com.foodorder.aichat.client.AiEngineClient;
import com.foodorder.aichat.client.AiEngineStreamClient;
import com.foodorder.aichat.client.AiEngineStreamScope;
import com.foodorder.aichat.client.dto.AiEngineStepRequest;
import com.foodorder.aichat.client.dto.AiEngineStepRequest.*;
import com.foodorder.aichat.config.PythonAiEngineProperties;
import com.foodorder.aichat.dto.AssistantTurnDTO;
import com.foodorder.aichat.resilience.AiProviderSyncCallExecutor;
import com.foodorder.aichat.resilience.PythonEngineMetrics;
import com.foodorder.aichat.resilience.PythonEngineMetrics.Outcome;
import com.foodorder.aichat.resilience.PythonEngineMetrics.Stage;
import com.foodorder.aichat.client.dto.AiEngineStepResponse;
import com.foodorder.aichat.service.impl.PythonChatSessionService;
import com.foodorder.aichat.service.impl.PythonToolResultView;
import com.foodorder.aichat.service.impl.PythonTaskStateStore;
import com.foodorder.aichat.vo.ChatMessageVO;
import com.foodorder.common.exception.BusinessException;
import feign.Request;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** 整轮固定 Python，不做跨引擎重试；工具执行和公开响应始终留在 Java。 */
public class PythonAiEngineService {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(PythonAiEngineService.class);
    public static final Set<String> READ_TOOLS = Set.of("search_merchants", "get_merchant", "search_dishes",
            "get_dish_detail", "get_user_orders", "get_order_detail");
    private final AiEngineClient client;
    private final ToolExecutor tools;
    private final PythonChatSessionService sessions;
    private final PythonAiEngineProperties properties;
    private final AiProviderSyncCallExecutor executor;
    private final ObjectMapper mapper;
    private final PythonToolResultView resultView;
    private final PythonEngineMetrics metrics;
    private final PythonProposalService proposals;
    private final PythonTaskStateStore taskStates;
    private final AiEngineStreamClient streamClient;

    public PythonAiEngineService(AiEngineClient client, ToolExecutor tools, PythonChatSessionService sessions,
                                 PythonAiEngineProperties properties, AiProviderSyncCallExecutor executor,
                                 ObjectMapper mapper) {
        this(client, tools, sessions, properties, executor, mapper, PythonEngineMetrics.noop());
    }

    public PythonAiEngineService(AiEngineClient client, ToolExecutor tools, PythonChatSessionService sessions,
                                 PythonAiEngineProperties properties, AiProviderSyncCallExecutor executor,
                                 ObjectMapper mapper, PythonEngineMetrics metrics) {
        this(client,tools,sessions,properties,executor,mapper,metrics,null);
    }

    public PythonAiEngineService(AiEngineClient client, ToolExecutor tools, PythonChatSessionService sessions,
                                 PythonAiEngineProperties properties, AiProviderSyncCallExecutor executor,
                                 ObjectMapper mapper, PythonEngineMetrics metrics, PythonProposalService proposals) {
        this(client, tools, sessions, properties, executor, mapper, metrics, proposals, null);
    }

    public PythonAiEngineService(AiEngineClient client, ToolExecutor tools, PythonChatSessionService sessions,
                                 PythonAiEngineProperties properties, AiProviderSyncCallExecutor executor,
                                 ObjectMapper mapper, PythonEngineMetrics metrics, PythonProposalService proposals,
                                 PythonTaskStateStore taskStates) {
        this(client, tools, sessions, properties, executor, mapper, metrics, proposals, taskStates, null);
    }

    public PythonAiEngineService(AiEngineClient client, ToolExecutor tools, PythonChatSessionService sessions,
                                 PythonAiEngineProperties properties, AiProviderSyncCallExecutor executor,
                                 ObjectMapper mapper, PythonEngineMetrics metrics, PythonProposalService proposals,
                                 PythonTaskStateStore taskStates, AiEngineStreamClient streamClient) {
        this.client = client;
        this.tools = tools;
        this.sessions = sessions;
        this.properties = properties;
        this.executor = executor;
        this.mapper = mapper;
        this.resultView = new PythonToolResultView(mapper);
        this.metrics = metrics;
        this.proposals = proposals;
        this.taskStates = taskStates;
        this.streamClient = streamClient;
    }

    public boolean streamAvailable(Long userId, String role) {
        return streamClient != null && properties.isStreamEnabled() && eligible(userId, role);
    }

    public com.foodorder.aichat.vo.AssistantTurnVO propose(Long userId,String username,String role,AssistantTurnDTO request) {
        requireAccount(userId,role);
        if (proposals==null) throw new BusinessException(403,"实验提案阶段未开放");
        return proposals.turn(userId,username,role,request);
    }

    public String proposalStage(Long userId,String role) {
        return eligible(userId,role) ? properties.getProposalStage().name() : "NONE";
    }

    public boolean eligible(Long userId, String role) {
        return userId != null && userId > 0 && "USER".equals(role) && properties.getUserIds().contains(userId);
    }

    public boolean supports(Long userId, String role, AssistantTurnDTO request) {
        if (!eligible(userId, role) || request.getIntent() != null) { return false; }
        PythonChatSessionService.requireConversationId(request.getConversationId());
        if ((request.getOrderId() != null && request.getOrderId() <= 0)
                || (request.getMerchantId() != null && request.getMerchantId() <= 0)) {
            throw new BusinessException(400, "页面辅助编号不合法");
        }
        return true;
    }

    public List<ChatMessageVO> history(Long userId, String role, String conversationId) {
        requireAccount(userId, role);
        return sessions.history(userId, role, conversationId);
    }

    public void append(Long userId, String role, String conversationId, String messageRole, String content) {
        requireAccount(userId, role);
        sessions.append(userId, role, conversationId, messageRole, content);
    }

    public void clear(Long userId, String role, String conversationId) {
        requireAccount(userId, role);
        sessions.clear(userId, role, conversationId);
        if (taskStates != null) { taskStates.clear(userId, role, conversationId); }
    }

    private void requireAccount(Long userId, String role) {
        if (!eligible(userId, role)) { throw new BusinessException(403, "当前账号未开放实验会话"); }
    }

    public String reply(AssistantRequestContext context, List<ChatMessageVO> messages,
                        ToolExecutionCollector collector) {
        return reply(context, messages, collector, null);
    }

    public String reply(AssistantRequestContext context, List<ChatMessageVO> messages,
                        ToolExecutionCollector collector, String conversationId) {
        return reply(context, messages, collector, conversationId, null);
    }

    public String replyStream(AssistantRequestContext context, List<ChatMessageVO> messages,
                              ToolExecutionCollector collector, String conversationId, AiEngineStreamScope scope) {
        if (!streamAvailable(context.userId(), context.role())) {
            throw new BusinessException(403, "实验流式会话当前不可用");
        }
        return reply(context, messages, collector, conversationId, java.util.Objects.requireNonNull(scope));
    }

    private String reply(AssistantRequestContext context, List<ChatMessageVO> messages,
                         ToolExecutionCollector collector, String conversationId, AiEngineStreamScope scope) {
        long started = System.nanoTime();
        Outcome outcome = Outcome.OK;
        String incoming = org.slf4j.MDC.get("traceId");
        String traceId = incoming != null && incoming.matches("[A-Za-z0-9-]{1,64}") ? incoming : java.util.UUID.randomUUID().toString();
        long deadline = System.nanoTime() + executor.getDeadline().toNanos();
        try {
            requireAccount(context.userId(), context.role());
            return executor.execute(() -> {
                String previous = org.slf4j.MDC.get("traceId");
                org.slf4j.MDC.put("traceId", traceId);
                metrics.workerStarted();
                try (var binding = scope == null ? null : scope.bind()) {
                    return steps(context, messages, collector, deadline, conversationId, scope);
                }
                finally {
                    metrics.workerEnded();
                    if (previous == null) { org.slf4j.MDC.remove("traceId"); }
                    else { org.slf4j.MDC.put("traceId", previous); }
                }
            });
        } catch (TimeoutException ex) {
            outcome = Outcome.DEADLINE;
            throw new BusinessException(504, "实验助手响应超时，请稍后重试");
        } catch (InterruptedException ex) {
            outcome = Outcome.CANCELLED;
            Thread.currentThread().interrupt();
            throw new BusinessException(503, "实验助手请求已取消");
        } catch (RejectedExecutionException ex) {
            outcome = Outcome.OVERLOADED;
            throw new BusinessException(429, "智能助手繁忙，请稍后重试");
        } catch (ExecutionException ex) {
            outcome = PythonEngineMetrics.failure(ex.getCause());
            if (outcome == Outcome.OVERLOADED) { throw new BusinessException(429, "实验助手繁忙，请稍后重试"); }
            if (ex.getCause() instanceof BusinessException business) { throw business; }
            throw new BusinessException(503, "实验助手暂不可用，请稍后重试");
        } catch (RuntimeException ex) {
            outcome = PythonEngineMetrics.failure(ex);
            throw ex;
        } finally {
            if (scope != null) { scope.cancel(); }
            metrics.duration(Stage.TURN, outcome, started);
            log.info("python_bridge traceId={} outcome={} durationMs={}", traceId, outcome,
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
        }
    }

    private String steps(AssistantRequestContext context, List<ChatMessageVO> messages,
                         ToolExecutionCollector collector, long deadline, String conversationId,
                         AiEngineStreamScope scope) throws Exception {
        var state = taskStates == null || conversationId == null ? null
                : taskStates.load(context.userId(), context.role(), conversationId);
        TaskContext taskContext = state == null ? null : new TaskContext(state.query().topic(),
                state.query().subjectId(), state.selection() != null);
        PythonTaskStateStore.Query nextQuery = pendingReference(messages.getLast().getContent());
        List<ToolDefinition> definitions = tools.definitions(context, READ_TOOLS).stream().map(definition -> {
            try { return new ToolDefinition(definition.name(), definition.description(), mapper.readTree(definition.inputSchema())); }
            catch (Exception ex) { throw invalid(); }
        }).toList();
        Set<String> allowed = definitions.stream().map(ToolDefinition::name).collect(java.util.stream.Collectors.toSet());
        List<HistoryMessage> history = new ArrayList<>(messages.subList(0, messages.size() - 1).stream()
                .filter(message -> Set.of("user", "assistant").contains(message.getRole()))
                .map(message -> new HistoryMessage(message.getRole(), boundedHistory(message.getContent())))
                .toList());
        String content = messages.getLast().getContent();
        var exchanges = new ArrayList<ToolExchange>();
        var executed = new HashMap<String, ToolResult>();
        var callsById = new HashMap<String, ToolCall>();
        int callCount = 0;
        for (int step = 0; step <= 3; step++) {
            if (scope != null) { scope.check(); }
            long remaining = remainingMs(deadline);
            var request = new AiEngineStepRequest("1", context.requestId(), "step-" + step, "user-v1", "USER",
                    history, content, new PageContext(stringId(context.orderId()), stringId(context.merchantId())),
                    definitions, List.copyOf(exchanges), new Budget(remaining, 3 - step, 6 - callCount, 1024), taskContext);
            // 优先移除最旧历史；工具事实不静默丢弃，仍超预算就明确失败。
            while (mapper.writeValueAsBytes(request).length > 6500 && !history.isEmpty()) {
                history.removeFirst();
                request = new AiEngineStepRequest(request.version(), request.turnId(), request.stepId(),
                        request.promptVersion(), request.role(), List.copyOf(history), request.content(),
                        request.pageContext(), request.allowedTools(), request.toolExchanges(), request.budget(), taskContext);
            }
            if (mapper.writeValueAsBytes(request).length > 6500) {
                throw new BusinessException(413, "本轮查询内容超过实验上下文上限，请缩小查询范围");
            }
            int connect = (int) Math.min(2000, Math.max(1, remaining / 4));
            int read = (int) Math.min(properties.getReadTimeoutMs(), Math.max(1, remaining - connect - 200));
            AiEngineStepResponse response;
            long stepStarted = System.nanoTime();
            Outcome stepOutcome = Outcome.OK;
            try {
                var options = new Request.Options(connect, TimeUnit.MILLISECONDS, read, TimeUnit.MILLISECONDS, false);
                response = scope == null ? client.step(request, options) : streamClient.stream(request, options);
            } catch (RuntimeException ex) {
                stepOutcome = PythonEngineMetrics.failure(ex);
                throw ex;
            } finally { metrics.duration(Stage.STEP, stepOutcome, stepStarted); }
            remainingMs(deadline);
            if (response == null || !"1".equals(response.version()) || !context.requestId().equals(response.turnId())
                    || !("step-" + step).equals(response.stepId())) { throw invalid(); }
            if ("final".equals(response.type())) {
                if (response.content() == null || response.content().isBlank() || response.content().length() > 16000
                        || response.calls() == null || !response.calls().isEmpty()) { throw invalid(); }
                if (state != null && nextQuery != null) {
                    taskStates.query(context.userId(), context.role(), conversationId, state.revision(), nextQuery);
                }
                return response.content();
            }
            if (!"tool_calls".equals(response.type()) || step == 3 || response.calls().isEmpty()
                    || callCount + response.calls().size() > 6) { throw invalid(); }
            // 全批次验证后才执行；半截/越权/超大参数不能触发前半批业务查询。
            var batchIds = new java.util.HashSet<String>();
            for (ToolCall call : response.calls()) {
                if (!batchIds.add(call.callId()) || !allowed.contains(call.name())
                        || call.arguments().toString().getBytes(StandardCharsets.UTF_8).length > 4096) { throw invalid(); }
                tools.validateSuggestion(call.name(), call.arguments(), context);
                ToolCall previous = callsById.get(call.callId());
                if (previous != null && !previous.equals(call)) { throw invalid(); }
            }
            var results = new ArrayList<ToolResult>();
            var newCalls = new ArrayList<ToolCall>();
            for (ToolCall call : response.calls()) {
                if (scope != null) { scope.check(); }
                remainingMs(deadline);
                ToolResult result = executed.get(call.callId());
                if (result == null) {
                    Map<String, Object> input = mapper.convertValue(call.arguments(),
                            new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() { });
                    var actionResult = tools.execute(call.name(), input, context, collector);
                    metrics.tool(PythonEngineMetrics.Tool.valueOf(call.name().toUpperCase(java.util.Locale.ROOT)), actionResult.success());
                    result = resultView.view(call.callId(), actionResult);
                    if (mapper.writeValueAsBytes(result.data()).length > 16384) { throw invalid(); }
                    executed.put(call.callId(), result);
                    callsById.put(call.callId(), call);
                    newCalls.add(call);
                    results.add(result);
                }
            }
            // 重复调用复用结果；请求轨迹中同 callId 只保留一次，轮次仍消耗预算。
            if (!newCalls.isEmpty()) {
                exchanges.add(new ToolExchange(List.copyOf(newCalls), List.copyOf(results)));
                nextQuery = newCalls.size() == 1 && "ok".equals(results.getFirst().status())
                        ? queryReference(newCalls.getFirst()) : PythonTaskStateStore.Query.empty();
            }
            callCount += response.calls().size();
        }
        throw invalid();
    }

    private PythonTaskStateStore.Query queryReference(ToolCall call) {
        String topic = switch (call.name()) {
            case "get_order_detail" -> "orders";
            case "get_dish_detail" -> "dishes";
            case "get_merchant" -> "merchants";
            default -> "none";
        };
        String field = switch (topic) {
            case "orders" -> "orderId";
            case "dishes" -> "dishId";
            case "merchants" -> "merchantId";
            default -> null;
        };
        return field == null ? PythonTaskStateStore.Query.empty()
                : new PythonTaskStateStore.Query(topic, call.arguments().path(field).asText());
    }

    private PythonTaskStateStore.Query pendingReference(String content) {
        // 仅记录明确缺编号的查询任务；不从模型答复或历史文本恢复槽位。
        if (content.matches("(?:查看|看看|查)?(?:这个|这道)?(?:菜品|菜|商品)详情[？?。!！\\s]*")) {
            return new PythonTaskStateStore.Query("dishes", null);
        }
        if (content.matches("(?:查看|看看|查)?(?:这个|这笔)?订单详情[？?。!！\\s]*")) {
            return new PythonTaskStateStore.Query("orders", null);
        }
        if (content.matches("(?:查看|看看|查)?(?:这个|这家)?(?:商家|餐厅|门店)详情[？?。!！\\s]*")) {
            return new PythonTaskStateStore.Query("merchants", null);
        }
        return null;
    }

    private long remainingMs(long deadline) {
        long remaining = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
        if (Thread.currentThread().isInterrupted() || remaining <= 0) {
            throw new BusinessException(504, "实验助手响应超时，请稍后重试");
        }
        return Math.min(25000, remaining);
    }

    private String stringId(Long value) { return value == null ? null : value.toString(); }
    private String boundedHistory(String content) {
        if (content.length() <= 4000) { return content; }
        return content.substring(0, 3950) + "\n[历史内容已截断，不可据此推断未展示事实]";
    }
    private BusinessException invalid() { return new BusinessException(502, "实验助手返回内容不符合约定，请稍后重试"); }
}
