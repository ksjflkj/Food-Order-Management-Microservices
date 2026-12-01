package com.foodorder.aichat.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AssistantTurnDTO {
    @NotBlank(message = "消息内容不能为空")
    @Size(max = 2000, message = "消息内容不能超过2000字")
    private String content;

    private Long orderId;
    private Long merchantId;
    private AssistantIntent intent;
    // 只声明会话意图；服务端仍校验 profile、账号和角色，不允许回退后混入普通历史。
    private Boolean experimentalSession;
    @jakarta.validation.Valid
    private AssistantProposalSelection proposalSelection;

    @NotBlank(message = "clientMessageId不能为空")
    @Size(max = 64, message = "clientMessageId不能超过64个字符")
    private String clientMessageId;

    @NotBlank(message = "conversationId不能为空")
    @Size(max = 64, message = "conversationId不能超过64个字符")
    private String conversationId;

}
