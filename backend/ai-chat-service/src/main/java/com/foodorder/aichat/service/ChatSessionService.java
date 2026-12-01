package com.foodorder.aichat.service;

import com.foodorder.aichat.vo.ChatMessageVO;

import java.util.List;

public interface ChatSessionService {
    void appendMessage(Long userId, String userRole, String messageRole, String content);

    List<ChatMessageVO> getHistory(Long userId, String username, String userRole);

    void clearSession(Long userId, String username, String userRole);

    boolean checkAndIncrementDailyCount(Long userId, String userRole, int dailyLimit);
}
