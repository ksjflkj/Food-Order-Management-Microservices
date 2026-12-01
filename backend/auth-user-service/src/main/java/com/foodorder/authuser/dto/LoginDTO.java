package com.foodorder.authuser.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class LoginDTO {
    @NotBlank(message = "请输入用户名或手机号")
    @Size(max = 64, message = "用户名或手机号长度不能超过64个字符")
    private String account;

    @NotBlank(message = "密码不能为空")
    @Size(max = 72, message = "密码长度不能超过72个字符")
    private String password;

    @Size(max = 64, message = "验证码标识不合法")
    private String captchaId;

    @Size(max = 16, message = "验证码长度不合法")
    private String captchaAnswer;

}
