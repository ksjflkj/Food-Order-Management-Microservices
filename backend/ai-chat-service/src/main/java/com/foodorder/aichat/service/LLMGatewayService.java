package com.foodorder.aichat.service;

import com.foodorder.aichat.vo.ChatMessageVO;
import org.springframework.ai.tool.ToolCallback;
import reactor.core.publisher.Flux;

import java.util.List;

public interface LLMGatewayService {
    String chat(String systemPrompt, List<ChatMessageVO> messages);

    String chatWithTools(
            String systemPrompt,
            List<ChatMessageVO> messages,
            List<ToolCallback> toolCallbacks
    );

    Flux<String> chatStream(String systemPrompt, List<ChatMessageVO> messages);

    Flux<String> chatStreamWithTools(
            String systemPrompt,
            List<ChatMessageVO> messages,
            List<ToolCallback> toolCallbacks
    );
}
