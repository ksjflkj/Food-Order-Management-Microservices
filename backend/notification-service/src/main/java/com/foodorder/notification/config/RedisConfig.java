package com.foodorder.notification.config;

import com.foodorder.notification.metrics.NotificationSseMetrics;
import com.foodorder.notification.sse.NotificationStreamSubscriber;
import com.foodorder.notification.sse.SseChannels;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * 订阅通知广播频道。容器为每个实例建立一条订阅，收到广播后由 subscriber 投递给本实例连接。
 */
@Configuration
public class RedisConfig {
    @Bean(destroyMethod = "shutdown")
    public ThreadPoolTaskExecutor notificationBroadcastExecutor(
            NotificationSseProperties properties,
            NotificationSseMetrics metrics
    ) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(properties.getBroadcastListenerThreads());
        executor.setMaxPoolSize(properties.getBroadcastListenerThreads());
        executor.setQueueCapacity(properties.getBroadcastListenerQueueCapacity());
        executor.setThreadNamePrefix("notification-broadcast-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        metrics.bindBroadcastExecutor(executor);
        return executor;
    }

    @Bean
    public RedisMessageListenerContainer notificationListenerContainer(
            RedisConnectionFactory connectionFactory,
            NotificationStreamSubscriber subscriber,
            @Qualifier("notificationBroadcastExecutor")
            ThreadPoolTaskExecutor notificationBroadcastExecutor
    ) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.setTaskExecutor(notificationBroadcastExecutor);
        container.addMessageListener(subscriber, new ChannelTopic(SseChannels.NOTIFICATION_STREAM));
        return container;
    }
}
