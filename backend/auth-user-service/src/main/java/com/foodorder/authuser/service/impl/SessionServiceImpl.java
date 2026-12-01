package com.foodorder.authuser.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.authuser.service.SessionService;
import com.foodorder.authuser.vo.SessionVO;
import com.foodorder.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@Slf4j
public class SessionServiceImpl implements SessionService {
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final SessionIndexService sessionIndexService;

    public SessionServiceImpl(
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            SessionIndexService sessionIndexService
    ) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.sessionIndexService = sessionIndexService;
    }

    @Override
    public List<SessionVO> listSessions(Long userId) {
        Map<String, SessionVO> sessions = new LinkedHashMap<>();
        sessionIndexService.forEachBatch(userId, sessionIds -> {
            List<String> keys = sessionIds.stream().map(id -> SessionIndexService.sessionKey(userId, id)).toList();
            List<String> values = redisTemplate.opsForValue().multiGet(keys);
            if (values == null) {
                throw new BusinessException(503, "认证状态暂不可用，请稍后再试");
            }
            List<String> missing = new ArrayList<>();
            for (int i = 0; i < sessionIds.size(); i++) {
                String sessionId = sessionIds.get(i);
                String json = values.get(i);
                if (json == null) {
                    missing.add(sessionId);
                    continue;
                }
                try {
                    // ZSCAN 允许重复返回同一成员，响应中仍只展示一个设备。
                    sessions.put(sessionId, toVO(sessionId, readMap(json)));
                } catch (JsonProcessingException | IllegalArgumentException exception) {
                    log.warn("解析会话数据失败: userId={}, sessionId={}", userId, sessionId);
                }
            }
            sessionIndexService.pruneMissing(userId, missing);
        });
        return sessions.values().stream().sorted(Comparator.comparing(
                SessionVO::getLastActiveAt, Comparator.nullsLast(Comparator.reverseOrder()))).toList();
    }

    @Override
    public void revokeSession(Long userId, String sessionId) {
        sessionIndexService.revokeSession(userId, sessionId);
    }

    @Override
    public void revokeAllOtherSessions(Long userId, String currentSessionId) {
        if (!SessionIndexService.validSessionId(currentSessionId)) {
            throw new BusinessException("会话标识无效");
        }
        sessionIndexService.forEachBatch(userId, sessionIds -> {
            for (String sessionId : sessionIds) {
                if (!currentSessionId.equals(sessionId)) {
                    sessionIndexService.revokeSession(userId, sessionId);
                }
            }
        });
    }

    private Map<String, Object> readMap(String json) throws JsonProcessingException {
        Map<String, Object> session = objectMapper.readValue(json, new TypeReference<>() {
        });
        if (session == null) {
            throw new IllegalArgumentException("session data is null");
        }
        return session;
    }

    private SessionVO toVO(String sessionId, Map<String, Object> session) {
        SessionVO vo = new SessionVO();
        vo.setSessionId(sessionId);
        vo.setDeviceType(stringValue(session.get("deviceType")));
        vo.setDeviceName(stringValue(session.get("deviceName")));
        vo.setOsName(stringValue(session.get("osName")));
        vo.setOsVersion(stringValue(session.get("osVersion")));
        vo.setBrowserName(stringValue(session.get("browserName")));
        vo.setBrowserVersion(stringValue(session.get("browserVersion")));
        vo.setIp(stringValue(session.get("ip")));
        vo.setCreatedAt(toInstant(session.get("createdAt")));
        vo.setLastActiveAt(toInstant(session.get("lastActiveAt")));
        return vo;
    }

    private Instant toInstant(Object value) {
        if (value instanceof Number number) {
            return Instant.ofEpochMilli(number.longValue());
        }
        return null;
    }

    private String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }

}
