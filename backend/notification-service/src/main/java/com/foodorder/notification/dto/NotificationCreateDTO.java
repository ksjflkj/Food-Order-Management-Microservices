package com.foodorder.notification.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class NotificationCreateDTO {
    @Size(max = 32, message = "接收人类型长度不能超过32个字符")
    @Pattern(regexp = "ADMIN|USER|MERCHANT", message = "接收人类型不合法")
    private String receiverType;
    private Long receiverId;
    @NotBlank(message = "通知分类不能为空")
    @Size(max = 64, message = "通知分类长度不能超过64个字符")
    @Pattern(
            regexp = "ORDER|REFUND|AFTER_SALE|ARBITRATION|MERCHANT_AUDIT|WITHDRAW|MERCHANT_CHAT",
            message = "通知分类不合法"
    )
    private String category;
    @NotBlank(message = "通知标题不能为空")
    @Size(max = 128, message = "通知标题长度不能超过128个字符")
    private String title;
    @Size(max = 512, message = "通知内容长度不能超过512个字符")
    private String content;
    @Size(max = 64, message = "业务类型长度不能超过64个字符")
    private String bizType;
    private Long bizId;
    /**
     * 可选的显式幂等请求号。不传时服务端会按
     * (receiverType, receiverId, bizType, bizId, category, title) 派生签名，
     * 使既有调用方无需改动即获得幂等保护。
     */
    @Size(max = 191, message = "请求号长度不能超过191个字符")
    private String requestNo;
    @Size(max = 32, message = "通知级别长度不能超过32个字符")
    @Pattern(regexp = "INFO|WARNING", message = "通知级别不合法")
    private String level;

}
