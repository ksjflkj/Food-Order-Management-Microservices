package com.foodorder.authuser.service.impl;

import com.foodorder.authuser.service.DeviceInfoParser;
import org.springframework.stereotype.Service;
import ua_parser.Client;
import ua_parser.Parser;

import java.util.HashMap;
import java.util.Map;

@Service
public class DeviceInfoParserImpl implements DeviceInfoParser {
    private final Parser uaParser;

    public DeviceInfoParserImpl() {
        this.uaParser = new Parser();
    }

    @Override
    public Map<String, Object> parse(String userAgent) {
        Map<String, Object> deviceInfo = new HashMap<>();

        if (userAgent == null || userAgent.isBlank()) {
            deviceInfo.put("deviceType", "unknown");
            deviceInfo.put("deviceName", "Unknown Device");
            deviceInfo.put("osName", "Unknown");
            deviceInfo.put("osVersion", "");
            deviceInfo.put("browserName", "Unknown");
            deviceInfo.put("browserVersion", "");
            return deviceInfo;
        }

        try {
            Client client = uaParser.parse(userAgent);

            // 设备类型和名称
            String deviceFamily = client.device.family;
            if (deviceFamily != null && !deviceFamily.equals("Other")) {
                deviceInfo.put("deviceName", deviceFamily);
                deviceInfo.put("deviceType", inferDeviceType(deviceFamily));
            } else {
                deviceInfo.put("deviceName", "Unknown Device");
                deviceInfo.put("deviceType", "desktop");
            }

            // 操作系统
            String osFamily = client.os.family;
            String osVersion = formatVersion(client.os.major, client.os.minor, client.os.patch);
            deviceInfo.put("osName", osFamily != null ? osFamily : "Unknown");
            deviceInfo.put("osVersion", osVersion);

            // 浏览器
            String browserFamily = client.userAgent.family;
            String browserVersion = formatVersion(
                    client.userAgent.major,
                    client.userAgent.minor,
                    client.userAgent.patch
            );
            deviceInfo.put("browserName", browserFamily != null ? browserFamily : "Unknown");
            deviceInfo.put("browserVersion", browserVersion);

        } catch (Exception ex) {
            // 解析失败时返回默认值
            deviceInfo.put("deviceType", "unknown");
            deviceInfo.put("deviceName", "Parse Failed");
            deviceInfo.put("osName", "Unknown");
            deviceInfo.put("osVersion", "");
            deviceInfo.put("browserName", "Unknown");
            deviceInfo.put("browserVersion", "");
        }

        return deviceInfo;
    }

    private String inferDeviceType(String deviceFamily) {
        String lower = deviceFamily.toLowerCase();
        if (lower.contains("iphone") || lower.contains("android") || lower.contains("mobile")) {
            return "mobile";
        }
        if (lower.contains("ipad") || lower.contains("tablet")) {
            return "tablet";
        }
        return "desktop";
    }

    private String formatVersion(String major, String minor, String patch) {
        StringBuilder version = new StringBuilder();
        if (major != null) {
            version.append(major);
            if (minor != null) {
                version.append(".").append(minor);
                if (patch != null) {
                    version.append(".").append(patch);
                }
            }
        }
        return version.toString();
    }
}
