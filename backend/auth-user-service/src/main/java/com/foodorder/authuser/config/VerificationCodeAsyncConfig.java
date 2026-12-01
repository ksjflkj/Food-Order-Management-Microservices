package com.foodorder.authuser.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.aop.interceptor.AsyncUncaughtExceptionHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.AsyncConfigurer;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
@EnableAsync(proxyTargetClass = true)
@Slf4j
public class VerificationCodeAsyncConfig implements AsyncConfigurer {
    @Bean
    public ThreadPoolTaskExecutor verificationCodeExecutor() {
        // 两种注册状态都先入同一个有界队列，HTTP 响应不等待查库或验证码生成。
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("verification-code-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(5);
        return executor;
    }

    @Override
    public AsyncUncaughtExceptionHandler getAsyncUncaughtExceptionHandler() {
        // 不记录方法参数或异常正文，避免异步失败日志带出手机号、验证码或凭据。
        return (failure, method, arguments) -> log.error(
                "验证码请求处理失败: operation={}, type={}", method.getName(), failure.getClass().getSimpleName());
    }
}
