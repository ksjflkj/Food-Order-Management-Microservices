package com.foodorder.common.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import lombok.Getter;
import lombok.Setter;

@ConfigurationProperties(prefix = "foodorder.gateway-auth")
@Getter
@Setter
public class GatewayAuthProperties {
    private String tokenSha256;

}
