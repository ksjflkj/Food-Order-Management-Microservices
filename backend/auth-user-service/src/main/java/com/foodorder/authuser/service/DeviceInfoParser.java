package com.foodorder.authuser.service;

import java.util.Map;

public interface DeviceInfoParser {
    /**
     * 从 User-Agent 解析设备信息
     *
     * @param userAgent User-Agent 字符串
     * @return 包含设备信息的 Map
     */
    Map<String, Object> parse(String userAgent);
}
