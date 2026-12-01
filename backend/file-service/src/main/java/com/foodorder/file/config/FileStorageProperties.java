package com.foodorder.file.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import lombok.Getter;
import lombok.Setter;

import java.time.Duration;

@ConfigurationProperties(prefix = "upload")
@Getter
@Setter
public class FileStorageProperties {
    private String path = "./uploads";
    private int requestLimit = 20;
    private Duration rateWindow = Duration.ofMinutes(1);
    private long userQuotaBytes = 100L * 1024 * 1024;
}
