package com.foodorder.marketing.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class MarketingClockConfig {
    @Bean
    public Clock marketingClock() {
        return Clock.systemDefaultZone();
    }
}
