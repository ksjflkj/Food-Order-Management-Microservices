package com.foodorder.aichat.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.aichat.assistant.tool.ToolExecutor;
import com.foodorder.aichat.client.AiEngineClient;
import com.foodorder.aichat.client.AiEngineStreamClient;
import com.foodorder.aichat.resilience.AiProviderSyncCallExecutor;
import com.foodorder.aichat.resilience.PythonEngineMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import com.foodorder.aichat.service.PythonAiEngineService;
import com.foodorder.aichat.service.PythonProposalService;
import com.foodorder.aichat.service.ChatSessionService;
import com.foodorder.aichat.service.impl.PythonProposalLedger;
import com.foodorder.aichat.assistant.action.AssistantActionService;
import com.foodorder.aichat.client.OrderActionClient;
import com.foodorder.aichat.service.impl.PythonChatSessionService;
import com.foodorder.aichat.service.impl.PythonTaskStateStore;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.RedisTemplate;

@Configuration(proxyBeanMethods = false)
@Profile("python-ai-engine")
@EnableConfigurationProperties(PythonAiEngineProperties.class)
public class PythonAiEngineConfiguration {
    @Bean
    PythonTaskStateStore pythonTaskStateStore(RedisTemplate<String, Object> redis, ObjectMapper mapper,
                                              AiProperties properties) {
        return new PythonTaskStateStore(redis, mapper, properties);
    }
    @Bean
    PythonProposalLedger pythonProposalLedger(RedisTemplate<String,Object> redis) { return new PythonProposalLedger(redis); }

    @Bean
    PythonProposalService pythonProposalService(AiEngineClient client,ToolExecutor tools,PythonAiEngineProperties properties,
            AiProviderSyncCallExecutor executor,PythonEngineMetrics metrics,PythonProposalLedger ledger,
            ObjectProvider<AssistantActionService> actions,ObjectProvider<ChatSessionService> quota,
            PythonChatSessionService sessions,ObjectProvider<OrderActionClient> orders,ObjectMapper mapper,AiProperties ai,
            PythonTaskStateStore taskStates) {
        return new PythonProposalService(client,tools,properties,executor,metrics,ledger,actions.getIfAvailable(),
                quota.getIfAvailable(),sessions,orders.getIfAvailable(),mapper,ai.getChat().getDailyLimit(),taskStates);
    }
    @Bean
    PythonEngineMetrics pythonEngineMetrics(ObjectProvider<MeterRegistry> registry) {
        MeterRegistry available = registry.getIfAvailable();
        return available == null ? PythonEngineMetrics.noop() : new PythonEngineMetrics(available);
    }

    @Bean
    PythonChatSessionService pythonChatSessionService(RedisTemplate<String, Object> redis, ObjectMapper mapper,
                                                     AiProperties properties, PythonEngineMetrics metrics) {
        return new PythonChatSessionService(redis, mapper, properties, metrics);
    }

    @Bean
    PythonAiEngineService pythonAiEngineService(AiEngineClient client, ToolExecutor tools,
            PythonChatSessionService sessions, PythonAiEngineProperties properties,
            AiProviderSyncCallExecutor executor, ObjectMapper mapper, PythonEngineMetrics metrics, PythonProposalService proposals,
            PythonTaskStateStore taskStates, AiEngineStreamClient streamClient) {
        return new PythonAiEngineService(client, tools, sessions, properties, executor, mapper, metrics, proposals, taskStates, streamClient);
    }
}
