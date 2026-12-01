package com.foodorder.authuser.vo;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ImageCaptchaVO {
    private String captchaId;
    /** PNG 的 base64,前端直接塞 img src="data:image/png;base64,..."。不回显答案。 */
    private String imageBase64;
}
