package com.foodorder.aichat.service;

import com.foodorder.aichat.dto.ChatMessageDTO;
import com.foodorder.aichat.vo.ChatMessageVO;
import com.foodorder.aichat.vo.ChatResponseVO;
import reactor.core.publisher.Flux;

import java.util.List;

public interface ChatService {
    ChatResponseVO sendMessage(Long userId, String username, String role, ChatMessageDTO dto);

    Flux<String> sendMessageStream(Long userId, String username, String role, ChatMessageDTO dto);

    List<ChatMessageVO> getHistory(Long userId, String username, String role);

    void clearSession(Long userId, String username, String role);
}
