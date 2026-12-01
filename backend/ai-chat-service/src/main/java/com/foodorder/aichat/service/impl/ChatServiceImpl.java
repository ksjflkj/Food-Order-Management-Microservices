package com.foodorder.aichat.service.impl;

import com.foodorder.aichat.config.AiProperties;
import com.foodorder.aichat.dto.ChatMessageDTO;
import com.foodorder.aichat.service.BusinessContextService;
import com.foodorder.aichat.service.ChatService;
import com.foodorder.aichat.service.ChatSessionService;
import com.foodorder.aichat.service.LLMGatewayService;
import com.foodorder.aichat.vo.ChatMessageVO;
import com.foodorder.aichat.vo.ChatResponseVO;
import com.foodorder.common.exception.BusinessException;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

@Service
public class ChatServiceImpl implements ChatService {
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private static final String USER_SYSTEM_PROMPT = """
            你是"小饿"，一位专业、友善的外卖平台智能客服助手。
            当前时间：%s
            用户账号：%s

            你的职责：
            1. 解答平台使用规则和常见售后问题
            2. 引导用户使用新版智能助手查询实时订单、商家、菜品和优惠券
            3. 在订单异常时引导用户进行投诉或联系人工客服
            4. 提供菜品和商家推荐建议

            行为准则：
            - 回答简洁友好，使用口语化中文
            - 该旧兼容入口不加载实时业务数据，不得编造订单、优惠券、商家或菜品信息
            - 涉及退款等敏感操作时，需要先向用户确认
            - 你只能提供解释、建议和页面引导，不能直接替用户执行取消订单、退款、确认收货等操作
            - 无法处理的问题，委婉引导用户联系人工客服
            - 严禁泄露其他用户的任何信息

            """;

    private static final String MERCHANT_SYSTEM_PROMPT = """
            你是"商家助手"，一位专业的外卖平台商家运营客服。
            当前时间：%s
            商家账号：%s

            你的职责：
            1. 帮助商家查看订单情况、营业数据、热销菜品
            2. 解答平台运营规则、活动参与方式
            3. 提供经营建议
            4. 协助处理用户投诉和差评

            行为准则：
            - 回答专业简洁，语气友好但偏商务
            - 该旧兼容入口不加载实时经营数据，需要实时数据时引导商家使用新版结构化助手
            - 可以主动提供运营建议
            - 你只能提供经营建议和操作指引，不能直接替商家接单、完成订单或处理退款
            """;

    private static final String ADMIN_SYSTEM_PROMPT = """
            你是"平台管理助手"，一位专业的外卖平台运营分析师。
            当前时间：%s
            管理员账号：%s

            你的职责：
            1. 提供平台整体运营数据分析
            2. 协助管理商家审核、优惠券/活动策略制定
            3. 分析平台异常情况
            4. 提供运营建议和行业趋势洞察

            行为准则：
            - 回答数据导向、专业严谨
            - 该旧兼容入口不加载实时平台数据，需要实时数据时引导管理员使用新版结构化助手
            - 涉及系统操作时，仅提供建议，提醒管理员到对应页面操作
            - 你只能提供分析和管理建议，不能直接替管理员审核商家、创建活动或执行仲裁
            """;

    private final ChatSessionService chatSessionService;
    private final LLMGatewayService llmGatewayService;
    private final BusinessContextService businessContextService;
    private final AiProperties aiProperties;

    public ChatServiceImpl(ChatSessionService chatSessionService,
                           LLMGatewayService llmGatewayService,
                           BusinessContextService businessContextService,
                           AiProperties aiProperties) {
        this.chatSessionService = chatSessionService;
        this.llmGatewayService = llmGatewayService;
        this.businessContextService = businessContextService;
        this.aiProperties = aiProperties;
    }

    @Override
    public ChatResponseVO sendMessage(Long userId, String username, String role, ChatMessageDTO dto) {
        String resolvedRole = resolveRole(role);
        int dailyLimit = aiProperties.getChat().getDailyLimit();
        if (!chatSessionService.checkAndIncrementDailyCount(userId, resolvedRole, dailyLimit)) {
            throw new BusinessException(429, limitMessage(dailyLimit));
        }

        List<ChatMessageVO> history = chatSessionService.getHistory(userId, username, resolvedRole);
        ChatMessageVO userMessage = new ChatMessageVO("user", dto.getContent(), LocalDateTime.now());
        chatSessionService.appendMessage(userId, resolvedRole, "user", dto.getContent());

        List<ChatMessageVO> messages = new ArrayList<>(history);
        messages.add(userMessage);

        String systemPrompt = buildSystemPrompt(userId, username, resolvedRole, dto);
        String aiReply = llmGatewayService.chat(systemPrompt, messages);
        chatSessionService.appendMessage(userId, resolvedRole, "assistant", aiReply);

        ChatResponseVO response = new ChatResponseVO();
        response.setContent(aiReply);
        response.setMessageCount(messages.size() + 1);
        return response;
    }

    @Override
    public Flux<String> sendMessageStream(Long userId, String username, String role, ChatMessageDTO dto) {
        String resolvedRole = resolveRole(role);
        int dailyLimit = aiProperties.getChat().getDailyLimit();
        if (!chatSessionService.checkAndIncrementDailyCount(userId, resolvedRole, dailyLimit)) {
            throw new BusinessException(429, limitMessage(dailyLimit));
        }

        List<ChatMessageVO> history = chatSessionService.getHistory(userId, username, resolvedRole);
        ChatMessageVO userMessage = new ChatMessageVO("user", dto.getContent(), LocalDateTime.now());
        chatSessionService.appendMessage(userId, resolvedRole, "user", dto.getContent());

        List<ChatMessageVO> messages = new ArrayList<>(history);
        messages.add(userMessage);

        String systemPrompt = buildSystemPrompt(userId, username, resolvedRole, dto);
        // StringBuffer 而非 StringBuilder：doOnNext 的追加与 doFinally 的读取可能落在不同线程
        // （取消信号常来自容器的 IO 线程），需要同步来保证已追加的片段对读取方可见。
        StringBuffer fullReply = new StringBuffer();
        return llmGatewayService.chatStream(systemPrompt, messages)
                .doOnNext(fullReply::append)
                // doFinally 而非 doOnComplete：客户端中断（取消）或流中途出错时 doOnComplete 不触发，
                // 已经生成并推给用户的内容全部丢失，历史里只剩一条没有回答的提问 —— 用户再问就是断片的上下文。
                // doFinally 覆盖完成/出错/取消三种终止，且保证只触发一次，不会重复落库。
                .doFinally(signal -> {
                    if (!fullReply.isEmpty()) {
                        chatSessionService.appendMessage(userId, resolvedRole, "assistant", fullReply.toString());
                    }
                });
    }

    @Override
    public List<ChatMessageVO> getHistory(Long userId, String username, String role) {
        return chatSessionService.getHistory(userId, username, resolveRole(role));
    }

    @Override
    public void clearSession(Long userId, String username, String role) {
        chatSessionService.clearSession(userId, username, resolveRole(role));
    }

    private String buildSystemPrompt(Long userId, String username, String role, ChatMessageDTO dto) {
        String currentTime = LocalDateTime.now().format(TIME_FORMATTER);
        String resolvedRole = resolveRole(role);
        if ("ADMIN".equals(resolvedRole)) {
            return ADMIN_SYSTEM_PROMPT.formatted(currentTime, username);
        }
        if ("MERCHANT".equals(resolvedRole)) {
            return MERCHANT_SYSTEM_PROMPT.formatted(currentTime, username);
        }
        return USER_SYSTEM_PROMPT.formatted(currentTime, username);
    }

    private String limitMessage(int dailyLimit) {
        return "您今日的咨询次数已达上限（" + dailyLimit + "次），请明天再来～";
    }

    private String resolveRole(String role) {
        return role == null || role.isBlank() ? "USER" : role;
    }
}
