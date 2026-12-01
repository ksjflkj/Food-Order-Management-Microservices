package com.foodorder.aichat.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import lombok.Getter;
import lombok.Setter;

import java.time.Duration;

@Configuration
@ConfigurationProperties(prefix = "ai")
@Getter
@Setter
public class AiProperties {
    private Chat chat = new Chat();
    private Assistant assistant = new Assistant();

    @Getter
    @Setter
    public static class Chat {
        private Integer maxHistoryRounds = 10;
        private Long sessionTtlSeconds = 7200L;
        private Integer dailyLimit = 100;

    }

    @Getter
    @Setter
    public static class Assistant {
        private Long actionTtlSeconds = 300L;
        /** 普通订单正式支付期限；管理员风险工具据此判断超时任务是否未按期收敛。 */
        private Duration orderPaymentTimeout = Duration.ofMinutes(15);

    }
}
