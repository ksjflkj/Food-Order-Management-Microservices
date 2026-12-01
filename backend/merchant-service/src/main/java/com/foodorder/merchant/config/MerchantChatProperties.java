package com.foodorder.merchant.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "foodorder.merchant.chat")
@Getter
@Setter
public class MerchantChatProperties {
    private boolean createEnabled;
    private boolean sendEnabled;
}
