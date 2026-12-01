package com.foodorder.aichat.config;

import com.foodorder.aichat.resilience.AiProviderSyncCallExecutor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Creates the fail-fast worker boundary for blocking AI provider calls. */
@Configuration(proxyBeanMethods = false)
public class AiProviderSyncCallConfig {
    @Bean(destroyMethod = "close")
    AiProviderSyncCallExecutor aiProviderSyncCallExecutor(AiProviderSyncCallProperties properties) {
        return AiProviderSyncCallExecutor.bounded(properties);
    }
}
