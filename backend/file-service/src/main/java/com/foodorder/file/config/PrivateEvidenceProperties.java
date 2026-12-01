package com.foodorder.file.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@ConfigurationProperties(prefix="foodorder.file.private-evidence")
public class PrivateEvidenceProperties {
    private boolean enabled;
    private String path="./private-evidence";
}
