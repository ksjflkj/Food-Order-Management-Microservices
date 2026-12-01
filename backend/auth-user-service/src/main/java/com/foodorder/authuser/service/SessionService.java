package com.foodorder.authuser.service;

import com.foodorder.authuser.vo.SessionVO;

import java.util.List;

public interface SessionService {
    List<SessionVO> listSessions(Long userId);

    void revokeSession(Long userId, String sessionId);

    void revokeAllOtherSessions(Long userId, String currentSessionId);
}
