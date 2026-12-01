package com.foodorder.authuser.service.impl;

import com.foodorder.authuser.service.CaptchaService;
import com.foodorder.authuser.vo.ImageCaptchaVO;
import com.foodorder.common.exception.BusinessException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
public class CaptchaServiceImpl implements CaptchaService {
    private static final String CODE_PREFIX = "captcha:";
    /**
     * 图形验证码单独一个前缀，不与手机号验证码共用 {@code captcha:<phone>}——
     * 后者的键就是手机号，而 captchaId 是 UUID，混在一起虽不会真撞，
     * 但两类码的 TTL 与消费语义不同，分开前缀让排障时一眼能分清。
     */
    private static final String IMAGE_PREFIX = "captcha:image:";
    private static final long CODE_EXPIRE_MINUTES = 5;
    /** 图形验证码是当场解的，2 分钟够用；留长了只是让 Redis 积压可被复用的条目。 */
    private static final long IMAGE_EXPIRE_MINUTES = 2;
    private static final String CAPTCHA_UNAVAILABLE_MESSAGE = "验证码服务暂时不可用，请稍后重试";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final RedisScript<String> VERIFY_AND_CONSUME_SCRIPT = new DefaultRedisScript<>("""
            local saved = redis.call('GET', KEYS[1])
            if not saved then
                return '0'
            end
            redis.call('DEL', KEYS[1])
            if saved == ARGV[1] then
                return '1'
            end
            return '0'
            """, String.class);

    private final StringRedisTemplate redisTemplate;
    private final ImageCaptchaGenerator imageCaptchaGenerator;
    private final LocalVerificationCodeEcho codeEcho;

    /**
     * 保留两参构造器给既有单测和直接调用方，回显固定关闭。
     */
    public CaptchaServiceImpl(StringRedisTemplate redisTemplate, ImageCaptchaGenerator imageCaptchaGenerator) {
        this(redisTemplate, imageCaptchaGenerator, LocalVerificationCodeEcho.disabled());
    }

    @Autowired
    public CaptchaServiceImpl(
            StringRedisTemplate redisTemplate,
            ImageCaptchaGenerator imageCaptchaGenerator,
            LocalVerificationCodeEcho codeEcho
    ) {
        this.redisTemplate = redisTemplate;
        this.imageCaptchaGenerator = imageCaptchaGenerator;
        this.codeEcho = codeEcho;
    }

    @Override
    public void sendCode(String phone) {
        String code = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
        try {
            redisTemplate.opsForValue().set(
                    CODE_PREFIX + phone,
                    code,
                    CODE_EXPIRE_MINUTES,
                    TimeUnit.MINUTES
            );
        } catch (DataAccessException e) {
            throw unavailable();
        }
        // 只在 Redis 写成功后回显：没存进去的码回显出来也验不过，只会误导排障。
        codeEcho.echo(phone, code);
    }

    @Override
    public boolean verifyCode(String phone, String code) {
        String result;
        try {
            result = redisTemplate.execute(
                    VERIFY_AND_CONSUME_SCRIPT,
                    List.of(CODE_PREFIX + phone),
                    code == null ? "" : code
            );
        } catch (DataAccessException e) {
            throw unavailable();
        }
        if ("1".equals(result)) {
            return true;
        }
        if ("0".equals(result)) {
            return false;
        }
        throw unavailable();
    }

    private BusinessException unavailable() {
        return new BusinessException(HttpStatus.SERVICE_UNAVAILABLE.value(), CAPTCHA_UNAVAILABLE_MESSAGE);
    }

    @Override
    public ImageCaptchaVO generateImageCaptcha() {
        ImageCaptchaGenerator.Rendered rendered = imageCaptchaGenerator.render();
        String captchaId = UUID.randomUUID().toString();
        try {
            redisTemplate.opsForValue().set(
                    IMAGE_PREFIX + captchaId,
                    rendered.answer().toLowerCase(),
                    IMAGE_EXPIRE_MINUTES,
                    TimeUnit.MINUTES
            );
        } catch (DataAccessException e) {
            throw unavailable();
        }

        ImageCaptchaVO vo = new ImageCaptchaVO();
        vo.setCaptchaId(captchaId);
        vo.setImageBase64(rendered.base64Image());
        return vo;
    }

    @Override
    public boolean verifyImageCaptcha(String captchaId, String answer) {
        if (captchaId == null || answer == null) {
            return false;
        }
        String result;
        try {
            result = redisTemplate.execute(
                    VERIFY_AND_CONSUME_SCRIPT,
                    List.of(IMAGE_PREFIX + captchaId),
                    answer.toLowerCase()
            );
        } catch (DataAccessException e) {
            throw unavailable();
        }
        if ("1".equals(result)) {
            return true;
        }
        if ("0".equals(result)) {
            return false;
        }
        throw unavailable();
    }
}
