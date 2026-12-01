package com.foodorder.aichat.config;

import com.foodorder.aichat.assistant.AssistantRemoteFanout;
import com.foodorder.common.trace.TraceIdTaskDecorator;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.time.Duration;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

@Configuration(proxyBeanMethods = false)
public class AssistantRemoteFanoutConfig {
    @Bean(name = "assistantRemoteFanoutExecutor")
    ThreadPoolTaskExecutor assistantRemoteFanoutExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(32);
        executor.setThreadNamePrefix("assistant-remote-");
        executor.setTaskDecorator(new TraceIdTaskDecorator());
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);
        return executor;
    }

    @Bean
    AssistantRemoteFanout assistantRemoteFanout(
            @Qualifier("assistantRemoteFanoutExecutor") Executor executor,
            @Value("${ai.assistant.remote-fanout-deadline:4s}") Duration deadline
    ) {
        return new AssistantRemoteFanout(executor, deadline);
    }
}
