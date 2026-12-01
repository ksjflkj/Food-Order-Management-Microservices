package com.foodorder.aichat.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.foodorder.aichat.assistant.action.AssistantActionService;
import com.foodorder.aichat.assistant.tool.*;
import com.foodorder.aichat.client.AiEngineClient;
import com.foodorder.aichat.client.OrderActionClient;
import com.foodorder.aichat.client.dto.AiEngineStepRequest;
import com.foodorder.aichat.client.dto.AiEngineStepRequest.*;
import com.foodorder.aichat.config.PythonAiEngineProperties;
import com.foodorder.aichat.config.PythonAiEngineProperties.ProposalStage;
import com.foodorder.aichat.dto.AssistantTurnDTO;
import com.foodorder.aichat.resilience.AiProviderSyncCallExecutor;
import com.foodorder.aichat.resilience.PythonEngineMetrics;
import com.foodorder.aichat.service.impl.PythonChatSessionService;
import com.foodorder.aichat.service.impl.PythonProposalLedger;
import com.foodorder.aichat.service.impl.PythonProposalLedger.Intent;
import com.foodorder.aichat.service.impl.PythonTaskStateStore;
import com.foodorder.aichat.vo.*;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.OutcomeStatus;
import feign.Request;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;

/** 单次模型建议后即回到 Java；提案结果和确认令牌永不回送 Python。 */
public class PythonProposalService {
    private static final org.slf4j.Logger log=org.slf4j.LoggerFactory.getLogger(PythonProposalService.class);
    private final AiEngineClient client;
    private final ToolExecutor tools;
    private final PythonAiEngineProperties properties;
    private final AiProviderSyncCallExecutor executor;
    private final PythonEngineMetrics metrics;
    private final PythonProposalLedger ledger;
    private final AssistantActionService actions;
    private final ChatSessionService quota;
    private final PythonChatSessionService sessions;
    private final OrderActionClient orders;
    private final ObjectMapper json;
    private final int dailyLimit;
    private final PythonTaskStateStore taskStates;

    public PythonProposalService(AiEngineClient client, ToolExecutor tools, PythonAiEngineProperties properties,
            AiProviderSyncCallExecutor executor, PythonEngineMetrics metrics, PythonProposalLedger ledger,
            AssistantActionService actions, ChatSessionService quota, PythonChatSessionService sessions,
            OrderActionClient orders, ObjectMapper json, int dailyLimit) {
        this(client, tools, properties, executor, metrics, ledger, actions, quota, sessions, orders, json, dailyLimit, null);
    }

    public PythonProposalService(AiEngineClient client, ToolExecutor tools, PythonAiEngineProperties properties,
            AiProviderSyncCallExecutor executor, PythonEngineMetrics metrics, PythonProposalLedger ledger,
            AssistantActionService actions, ChatSessionService quota, PythonChatSessionService sessions,
            OrderActionClient orders, ObjectMapper json, int dailyLimit, PythonTaskStateStore taskStates) {
        this.client=client; this.tools=tools; this.properties=properties; this.executor=executor;
        this.metrics=metrics; this.ledger=ledger; this.actions=actions; this.quota=quota; this.sessions=sessions;
        this.orders=orders; this.json=json; this.dailyLimit=dailyLimit;
        this.taskStates = taskStates;
        if (properties.getProposalStage()!=ProposalStage.NONE && (actions==null || quota==null
                || (properties.getProposalStage()==ProposalStage.AFTER_SALE && orders==null))) {
            throw new IllegalStateException("Python proposals require existing Java action, quota and business services");
        }
    }

    public AssistantTurnVO turn(Long userId, String username, String role, AssistantTurnDTO request) {
        var selection=request.getProposalSelection();
        if (userId==null || !"USER".equals(role) || !properties.getUserIds().contains(userId)
                || !Boolean.TRUE.equals(request.getExperimentalSession()) || request.getIntent()!=null || selection==null
                || properties.getProposalStage()==ProposalStage.NONE || selection.stage()!=properties.getProposalStage()) {
            throw new BusinessException(403,"当前账号或提案阶段未开放");
        }
        JsonNode input=canonical(selection.arguments(),0);
        if (!input.isObject() || input.toString().getBytes(StandardCharsets.UTF_8).length>4096) {
            throw new BusinessException(400,"提案选择不合法或过大");
        }
        ProposalStage stage=selection.stage();
        Intent intent=PythonProposalLedger.intent(userId,request.getConversationId(),request.getClientMessageId(),
                selection.selectionId(),stage.name(),input.toString());
        var context=new AssistantRequestContext("msg-"+UUID.randomUUID(),userId,username,role,
                request.getOrderId(),request.getMerchantId(),intent.actionId());
        if (tools.definitions(context,Set.of(stage.tool())).size()!=1) { throw new BusinessException(403,"提案工具当前不可用"); }
        tools.validateSuggestion(stage.tool(),selection.arguments(),context);
        if (stage==ProposalStage.ORDER && !"DELIVERY".equals(input.path("fulfillmentMode").asText())) {
            throw new BusinessException(400,"实验下单仅接受本人明确选择的配送报价");
        }
        String state=ledger.claim(intent);
        if(state.startsWith("ACTIVE:")) {
            AssistantActionVO active;
            try { active=actions.getAction(userId,role,state.substring(7)); }
            catch(BusinessException ex) {
                if(ex.getCode()==404) throw new BusinessException(425,"原提案结果尚未确认，请保留原选择查询，勿重新生成",OutcomeStatus.UNKNOWN);
                throw ex;
            }
            if(Set.of(com.foodorder.aichat.assistant.action.AssistantActionStatus.SUCCEEDED,
                    com.foodorder.aichat.assistant.action.AssistantActionStatus.FAILED,
                    com.foodorder.aichat.assistant.action.AssistantActionStatus.CANCELLED,
                    com.foodorder.aichat.assistant.action.AssistantActionStatus.EXPIRED).contains(active.getStatus())) {
                ledger.releaseConversation(intent,active.getActionId()); state=ledger.claim(intent);
            } else {
                return view(active.getActionId(),"原提案仍待处理，未生成新动作。请先在原确认卡片操作或查询结果。",
                        new ActionProposalVO(active.getActionId(),active.getType(),active.getStatus(),active.getSummary(),active.getExpiresAt(),null));
            }
        }
        if(state.startsWith("ACTIVE:")) throw new BusinessException(409,"当前会话已有待处理提案");
        if ("CONFLICT".equals(state)) { throw new BusinessException(409,"同一消息或选择编号不可更换提案参数"); }
        AssistantTurnVO existing=existing(userId,role,intent,stage);
        if (existing!=null) { return existing; }
        if (!"NEW".equals(state)) {
            if ("NO_PROPOSAL".equals(state)) { return view(intent.actionId(),"这次选择未生成提案，业务尚未执行。",null); }
            throw new BusinessException(425,"原提案仍在处理中或结果尚未确认，请保留意图编号查询，勿重新生成",OutcomeStatus.UNKNOWN);
        }
        long started=System.nanoTime();
        String incoming=org.slf4j.MDC.get("traceId");
        String trace=incoming!=null && incoming.matches("[A-Za-z0-9-]{1,64}") ? incoming : context.requestId();
        boolean submitted=false;
        var outcome=PythonEngineMetrics.Outcome.OK;
        try {
            if (taskStates != null) {
                // 只接收已通过 Java 类型/权限与意图绑定校验的明确选择，不读取聊天文本填槽。
                taskStates.selected(userId, role, request.getConversationId(), new PythonTaskStateStore.Selection(
                        selection.selectionId(), stage.name(), input, intent.actionId(),
                        List.of("JAVA_PREVIEW", "USER_CONFIRMATION")));
            }
            if (!quota.checkAndIncrementDailyCount(userId,role,dailyLimit)) { throw new BusinessException(429,"今日咨询额度已用完"); }
            sessions.append(userId,role,request.getConversationId(),"user",request.getContent());
            long deadline=System.nanoTime()+executor.getDeadline().toNanos();
            submitted=true;
            var creating=new java.util.concurrent.atomic.AtomicBoolean();
            AssistantTurnVO result=executor.execute(() -> {
                metrics.workerStarted();
                String previous=org.slf4j.MDC.get("traceId");
                org.slf4j.MDC.put("traceId",trace);
                try { return suggest(context,request,input,stage,intent,deadline,creating); }
                catch(Exception ex) {
                    if(!creating.get()) { try { ledger.finish(intent,"NO_PROPOSAL"); } catch(RuntimeException ignored) { } }
                    throw ex;
                }
                finally {
                    metrics.workerEnded();
                    if(previous==null) org.slf4j.MDC.remove("traceId"); else org.slf4j.MDC.put("traceId",previous);
                }
            });
            sessions.append(userId,role,request.getConversationId(),"assistant",result.getContent());
            return result;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt(); outcome=PythonEngineMetrics.Outcome.CANCELLED;
            uncertain(intent); throw new BusinessException(503,"提案请求已取消，请查询原提案",OutcomeStatus.UNKNOWN);
        } catch (TimeoutException ex) {
            outcome=PythonEngineMetrics.Outcome.DEADLINE; uncertain(intent);
            throw new BusinessException(504,"提案结果尚未确认，请查询原提案，勿重新生成",OutcomeStatus.UNKNOWN);
        } catch (RejectedExecutionException ex) {
            outcome=PythonEngineMetrics.Outcome.OVERLOADED; ledger.finish(intent,"NO_PROPOSAL");
            throw new BusinessException(429,"提案服务繁忙，请保留原意图编号");
        } catch (ExecutionException ex) {
            outcome=PythonEngineMetrics.failure(ex.getCause()); uncertain(intent);
            if(outcome==PythonEngineMetrics.Outcome.OVERLOADED)
                throw new BusinessException(429,"提案服务繁忙，请保留原意图编号",OutcomeStatus.UNKNOWN);
            if(ex.getCause() instanceof BusinessException business) throw business;
            throw new BusinessException(503,"提案结果尚未确认，请查询原提案",OutcomeStatus.UNKNOWN);
        } catch (RuntimeException ex) {
            outcome=PythonEngineMetrics.failure(ex);
            if(submitted) uncertain(intent); else ledger.finish(intent,"NO_PROPOSAL");
            throw ex;
        } finally {
            metrics.duration(PythonEngineMetrics.Stage.TURN,outcome,started);
            log.info("python_proposal traceId={} stage={} outcome={} durationMs={}",trace,stage,outcome,
                    TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-started));
        }
    }

    private AssistantTurnVO suggest(AssistantRequestContext context, AssistantTurnDTO request, JsonNode input,
            ProposalStage stage, Intent intent, long deadline,java.util.concurrent.atomic.AtomicBoolean creating) throws Exception {
        if (stage==ProposalStage.AFTER_SALE) { requireAfterSale(context.userId(),input); }
        long remaining=remaining(deadline);
        ObjectNode schema=json.createObjectNode(); schema.put("type","object"); schema.put("additionalProperties",false);
        // 只给不含业务内容的引用；地址、备注、售后原因和选择明细全部留在 Java。
        ObjectNode reference=json.createObjectNode().put("selectionRef",intent.selectionHash());
        schema.set("const",reference);
        ObjectNode fields=json.createObjectNode(); fields.set("selectionRef",json.createObjectNode());
        schema.set("properties",fields);
        var step=new AiEngineStepRequest("1",context.requestId(),"proposal-1","user-proposal-v1","USER",
                List.of(),"根据本人已提交的结构化选择，请请求生成一个待本人确认的提案。",new PageContext(null,null),
                List.of(new ToolDefinition(stage.tool(),"只请求生成本人已明确选择的待确认提案，不执行业务写入",schema)),
                List.of(),new Budget(remaining,1,1,1024));
        if(json.writeValueAsBytes(step).length>6500) throw new BusinessException(413,"本次提案选择超过上下文上限");
        com.foodorder.aichat.client.dto.AiEngineStepResponse response;
        long stepStart=System.nanoTime(); var result=PythonEngineMetrics.Outcome.OK;
        try { response=client.step(step,new Request.Options(1000,TimeUnit.MILLISECONDS,
                Math.max(1,Math.min(properties.getReadTimeoutMs(),remaining-1000)),TimeUnit.MILLISECONDS,false)); }
        catch (RuntimeException ex) { result=PythonEngineMetrics.failure(ex); throw ex; }
        finally { metrics.duration(PythonEngineMetrics.Stage.STEP,result,stepStart); }
        remaining(deadline);
        if(response==null || !"1".equals(response.version()) || !step.turnId().equals(response.turnId())
                || !step.stepId().equals(response.stepId())) throw invalid();
        if("final".equals(response.type())) {
            ledger.finish(intent,"NO_PROPOSAL");
            return view(context.requestId(),"本次未生成提案，业务尚未执行。请核对本人选择。",null);
        }
        if(!"tool_calls".equals(response.type()) || response.calls()==null || response.calls().size()!=1) throw invalid();
        var call=response.calls().getFirst();
        if(!stage.tool().equals(call.name()) || !reference.equals(call.arguments())) throw invalid();
        tools.validateSuggestion(call.name(),input,context);
        creating.set(true);
        ledger.finish(intent,"CREATING");
        remaining(deadline);
        var collector=new ToolExecutionCollector();
        var action=tools.execute(stage.tool(),json.convertValue(input,new com.fasterxml.jackson.core.type.TypeReference<Map<String,Object>>(){}),context,collector);
        metrics.tool(PythonEngineMetrics.Tool.valueOf(stage.tool().toUpperCase(Locale.ROOT)),action.success());
        if(!action.success() || !(action.data() instanceof ActionProposalVO proposal)) {
            boolean noProposal=!action.success() && Set.of("INVALID_ARGUMENTS","FORBIDDEN","NOT_FOUND","ORDER_CREATE_DISABLED").contains(action.code());
            ledger.finish(intent,noProposal ? "NO_PROPOSAL" : "UNKNOWN");
            return view(context.requestId(),noProposal ? "当前方案未生成，业务尚未执行。请核对选择后重新提交。"
                    : "未取得可确认的提案，业务尚未执行。请保留原意图查询结果，勿重复生成。",null);
        }
        if(!intent.actionId().equals(proposal.getActionId()) || proposal.getType()!=stage.actionType()) throw invalid();
        ledger.finish(intent,"READY");
        // 此后不能再调用 Python，确认令牌和完整预览只返回合法前端。
        return new AssistantTurnVO(context.requestId(),"方案已生成，业务尚未执行。请核对确认卡片后自行点击确认。",
                action.references(),List.of(),proposal);
    }

    private AssistantTurnVO existing(Long userId,String role,Intent intent,ProposalStage stage) {
        try {
            var action=actions.getAction(userId,role,intent.actionId());
            if(action.getType()!=stage.actionType()) throw new BusinessException(409,"原提案类型不一致");
            return view(intent.actionId(),"这是原提案的状态，未生成新动作。请在原确认卡片操作；若未收到令牌，可先取消原提案再明确重新选择。",
                    new ActionProposalVO(action.getActionId(),action.getType(),action.getStatus(),action.getSummary(),action.getExpiresAt(),null));
        } catch(BusinessException ex) { if(ex.getCode()==404) return null; throw ex; }
    }

    private void requireAfterSale(Long userId,JsonNode input) {
        var response=orders.afterSaleOptions(userId,input.path("orderId").longValue());
        if(response==null || response.getCode()!=200 || response.getData()==null) throw new BusinessException(503,"售后选项暂不可用");
        var options=response.getData();
        if(!options.enabled() || !options.canApply()) throw new BusinessException(409,"当前订单未开放独立售后申请");
        if(!Objects.equals(options.version(),input.path("expectedVersion").longValue())
                || !Objects.equals(options.fulfillmentVersion(),input.path("expectedFulfillmentVersion").longValue())) {
            throw new BusinessException(409,"售后或履约版本已变化，请重新选择并确认");
        }
    }

    private JsonNode canonical(JsonNode input,int depth) {
        if(input==null || depth>12) throw new BusinessException(400,"提案参数不合法");
        if(input.isObject()) { if(input.size()>100) throw new BusinessException(400,"提案字段过多"); var result=json.createObjectNode(); var names=new ArrayList<String>(); input.fieldNames().forEachRemaining(names::add);
            Collections.sort(names); for(String name:names) result.set(name,canonical(input.get(name),depth+1)); return result; }
        if(input.isArray()) { if(input.size()>100) throw new BusinessException(400,"提案明细过多"); var result=json.createArrayNode(); for(var item:input) result.add(canonical(item,depth+1)); return result; }
        if(input.isNumber()) { var number=input.decimalValue().stripTrailingZeros();
            return number.scale()<=0 ? json.getNodeFactory().numberNode(number.toBigIntegerExact()) : json.getNodeFactory().numberNode(number); }
        return input.deepCopy();
    }
    private long remaining(long deadline) { long value=TimeUnit.NANOSECONDS.toMillis(deadline-System.nanoTime());
        if(Thread.currentThread().isInterrupted() || value<=0) throw new BusinessException(504,"提案处理超时",OutcomeStatus.UNKNOWN); return Math.min(25000,value); }
    private void uncertain(Intent intent) { try { ledger.finish(intent,"UNKNOWN"); } catch(RuntimeException ignored) { /* 原占位与固定动作号仍阻止重建。 */ } }
    private AssistantTurnVO view(String id,String content,ActionProposalVO action) { return new AssistantTurnVO(id,content,List.of(),List.of(),action); }
    private BusinessException invalid() { return new BusinessException(502,"提案建议不符合本人明确选择，未执行业务写入"); }
}
