package com.foodorder.aichat.config;

import com.foodorder.aichat.service.LLMGatewayService;
import com.foodorder.aichat.service.impl.FallbackLLMGatewayService;
import com.foodorder.aichat.service.impl.LLMGatewayServiceImpl;
import com.foodorder.aichat.resilience.AiProviderMetrics;
import com.foodorder.aichat.resilience.AiProviderSyncCallExecutor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

@Configuration
public class AiConfig {
    @Bean
    @ConditionalOnMissingBean
    public LLMGatewayService llmGatewayService(
            ObjectProvider<ChatClient.Builder> builderProvider,
            @Value("${spring.ai.openai.api-key:}") String apiKey,
            AiStreamProperties streamProperties,
            ObjectProvider<AiProviderSyncCallExecutor> syncCallExecutorProvider,
            ObjectProvider<AiProviderMetrics> providerMetricsProvider
    ) {
        ChatClient.Builder builder = builderProvider.getIfAvailable();
        AiProviderMetrics providerMetrics = providerMetricsProvider.getIfAvailable(AiProviderMetrics::noop);
        if (builder == null || !StringUtils.hasText(apiKey)) {
            return new FallbackLLMGatewayService(providerMetrics);
        }
        AiProviderSyncCallExecutor syncCallExecutor = syncCallExecutorProvider.getIfAvailable();
        if (syncCallExecutor == null) {
            throw new IllegalStateException("AI provider sync call executor is not configured");
        }
        return new LLMGatewayServiceImpl(builder.build(), syncCallExecutor, streamProperties, providerMetrics);
    }
}
