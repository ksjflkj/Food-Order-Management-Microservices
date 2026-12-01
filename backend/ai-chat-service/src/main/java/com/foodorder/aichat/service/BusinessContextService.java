package com.foodorder.aichat.service;

import com.foodorder.aichat.dto.ChatMessageDTO;

public interface BusinessContextService {
    String buildUserContext(Long userId, String username, ChatMessageDTO dto);

    String buildMerchantContext(Long userId, String username, ChatMessageDTO dto);

    String buildAdminContext(Long userId, String username);
}
