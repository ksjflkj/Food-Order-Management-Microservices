package com.foodorder.authuser.service;

import com.foodorder.authuser.vo.ImageCaptchaVO;

public interface CaptchaService {
    void sendCode(String phone);

    boolean verifyCode(String phone, String code);

    ImageCaptchaVO generateImageCaptcha();

    boolean verifyImageCaptcha(String captchaId, String answer);
}
