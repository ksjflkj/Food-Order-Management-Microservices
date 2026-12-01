package com.foodorder.merchant.service.impl;

import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.time.LocalDateTime;

@Component
public class MerchantChatDispatch {
    private final ObjectProvider<MerchantNotificationDispatcher> dispatcher;
    private final ThreadPoolTaskExecutor executor;

    public MerchantChatDispatch(ObjectProvider<MerchantNotificationDispatcher> dispatcher) {
        this.dispatcher = dispatcher;
        executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(8);
        executor.setThreadNamePrefix("merchant-chat-notice-");
        executor.initialize();
    }

    public void afterCommit() {
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            executor.execute(
                                    () ->
                                            dispatcher
                                                    .getObject()
                                                    .dispatchDueNotifications(
                                                            LocalDateTime.now(), 50));
                        } catch (TaskRejectedException ignored) {
                            /* 有界队列满时由原持久化扫描恢复。 */
                        }
                    }
                });
    }

    @PreDestroy
    public void close() {
        executor.shutdown();
    }
}
