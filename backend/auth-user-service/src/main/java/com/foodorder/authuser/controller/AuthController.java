package com.foodorder.authuser.controller;

import com.foodorder.authuser.dto.LoginDTO;
import com.foodorder.authuser.dto.RegisterDTO;
import com.foodorder.authuser.dto.ResetPasswordDTO;
import com.foodorder.authuser.dto.SendCodeDTO;
import com.foodorder.authuser.exception.InvalidCredentialsException;
import com.foodorder.authuser.security.AuthOriginValidator;
import com.foodorder.authuser.security.JwtUtils;
import com.foodorder.authuser.service.AuthAuditService;
import com.foodorder.authuser.service.CaptchaService;
import com.foodorder.authuser.service.DeviceInfoParser;
import com.foodorder.authuser.service.RefreshTokenService;
import com.foodorder.authuser.service.SessionService;
import com.foodorder.authuser.service.UserService;
import com.foodorder.authuser.service.impl.AuthRateLimitServiceImpl;
import com.foodorder.authuser.service.impl.TokenVersionServiceImpl;
import com.foodorder.authuser.vo.ImageCaptchaVO;
import com.foodorder.authuser.vo.LoginHistoryVO;
import com.foodorder.authuser.vo.SessionVO;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static com.foodorder.common.security.RequestIdentity.requireUserId;

@Slf4j
@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final UserService userService;
    private final CaptchaService captchaService;
    private final JwtUtils jwtUtils;
    private final AuthRateLimitServiceImpl rateLimitService;
    private final TokenVersionServiceImpl tokenVersionService;
    private final RefreshTokenService refreshTokenService;
    private final DeviceInfoParser deviceInfoParser;
    private final AuthAuditService auditService;
    private final SessionService sessionService;
    private final AuthOriginValidator originValidator;

    @Value("${foodorder.auth.refresh-token-cookie-name:refresh_token}")
    private String refreshTokenCookieName;

    @Value("${foodorder.auth.refresh-token-expiration:604800000}")
    private long refreshTokenExpiration;

    @Value("${foodorder.auth.refresh-token-cookie-secure:false}")
    private boolean refreshTokenCookieSecure;

    @Value("${foodorder.auth.refresh-token-cookie-same-site:Strict}")
    private String refreshTokenCookieSameSite;

    @Value("${foodorder.auth.refresh-token-cookie-path:/api/auth}")
    private String refreshTokenCookiePath;

    @Autowired
    public AuthController(
            UserService userService,
            CaptchaService captchaService,
            JwtUtils jwtUtils,
            AuthRateLimitServiceImpl rateLimitService,
            TokenVersionServiceImpl tokenVersionService,
            RefreshTokenService refreshTokenService,
            DeviceInfoParser deviceInfoParser,
            AuthAuditService auditService,
            SessionService sessionService,
            AuthOriginValidator originValidator
    ) {
        this.userService = userService;
        this.captchaService = captchaService;
        this.jwtUtils = jwtUtils;
        this.rateLimitService = rateLimitService;
        this.tokenVersionService = tokenVersionService;
        this.refreshTokenService = refreshTokenService;
        this.deviceInfoParser = deviceInfoParser;
        this.auditService = auditService;
        this.sessionService = sessionService;
        this.originValidator = originValidator;
    }

    /** Compatibility constructor for direct callers using the first session-management contract. */
    public AuthController(
            UserService userService,
            CaptchaService captchaService,
            JwtUtils jwtUtils,
            AuthRateLimitServiceImpl rateLimitService,
            TokenVersionServiceImpl tokenVersionService,
            RefreshTokenService refreshTokenService,
            DeviceInfoParser deviceInfoParser,
            AuthAuditService auditService,
            SessionService sessionService
    ) {
        this(userService, captchaService, jwtUtils, rateLimitService, tokenVersionService,
                refreshTokenService, deviceInfoParser, auditService, sessionService, null);
    }

    /**
     * 保留旧的构造器，便于现有单测和直接调用方逐步迁移到 Refresh Token 能力。
     */
    public AuthController(
            UserService userService,
            CaptchaService captchaService,
            JwtUtils jwtUtils,
            AuthRateLimitServiceImpl rateLimitService,
            TokenVersionServiceImpl tokenVersionService
    ) {
        this(userService, captchaService, jwtUtils, rateLimitService, tokenVersionService,
                null, null, null, null, null);
    }

    @GetMapping("/ping")
    public Result<String> ping() {
        return Result.successMessage("auth-user-service running");
    }

    @PostMapping("/send-code")
    public Result<String> sendRegisterCode(@Valid @RequestBody SendCodeDTO dto, HttpServletRequest request) {
        rateLimitService.checkSendCode(dto.getPhone(), clientIp(request), "register");
        try {
            userService.sendRegisterCode(dto.getPhone());
        } catch (TaskRejectedException e) {
            throw new BusinessException(503, "验证码服务繁忙，请稍后重试");
        }
        return Result.successMessage("若该手机号可用于注册，验证码将发送至该号码");
    }

    @PostMapping("/guest")
    public Result<String> guestToken(HttpServletRequest request) {
        rateLimitService.checkGuestToken(clientIp(request));
        return Result.success(jwtUtils.generateGuestToken());
    }

    @PostMapping("/register")
    public Result<String> register(
            @Valid @RequestBody RegisterDTO registerDTO,
            HttpServletRequest request
    ) {
        String clientIp = clientIp(request);
        rateLimitService.checkRegister(registerDTO.getPhone(), clientIp);
        userService.register(registerDTO, clientIp, request.getHeader("User-Agent"));
        return Result.successMessage("注册成功");
    }

    @PostMapping("/captcha/image")
    public Result<ImageCaptchaVO> imageCaptcha(HttpServletRequest request) {
        rateLimitService.checkCaptchaImage(clientIp(request));
        return Result.success(captchaService.generateImageCaptcha());
    }

    @PostMapping("/login")
    public Result<Map<String, Object>> login(
            @Valid @RequestBody LoginDTO loginDTO,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        return loginInternal(loginDTO, request, response, true);
    }

    /** Backward-compatible overload for direct callers that do not need response cookies. */
    public Result<Map<String, Object>> login(LoginDTO loginDTO, HttpServletRequest request) {
        return loginInternal(loginDTO, request, null, false);
    }

    private Result<Map<String, Object>> loginInternal(
            LoginDTO loginDTO,
            HttpServletRequest request,
            HttpServletResponse response,
            boolean withRequestContext
    ) {
        String clientIp = clientIp(request);
        String userAgent = request.getHeader("User-Agent");
        rateLimitService.checkLogin(loginDTO.getAccount(), clientIp);
        // 账号级锁定在账号+IP 限流之后：前者挡高频，后者挡代理池换 IP 的低速爆破同一账号。
        long accountFailures = rateLimitService.checkAccountNotLocked(loginDTO.getAccount());
        // 分级挑战：账号维度失败够多，或该 IP 撒网换过太多账号名，都要先解图形验证码，
        // 否则每次请求都能白拿一次 BCrypt 计算。
        if (rateLimitService.requiresImageCaptcha(accountFailures, clientIp)) {
            requireImageCaptcha(loginDTO);
        }

        String sessionId = null;
        Long userId = null;
        try {
            Map<String, Object> rawResult = withRequestContext
                    ? userService.login(loginDTO, clientIp, userAgent)
                    : userService.login(loginDTO);
            // Service implementations and test doubles may return Map.of(...); keep the
            // response-cookie sanitization local to the controller instead of mutating
            // a potentially immutable service-owned map.
            Map<String, Object> result = rawResult == null
                    ? new java.util.HashMap<>()
                    : new java.util.HashMap<>(rawResult);
            userId = (Long) result.get("userId");
            sessionId = (String) result.get("sessionId");
            String refreshToken = (String) result.get("refreshToken");

            // 设置 refresh token 到 HttpOnly Cookie
            if (response != null && refreshToken != null) {
                writeRefreshTokenCookie(response, refreshToken, refreshTokenExpiration);

                // 从响应中移除 refreshToken，不通过 JSON 返回
                result.remove("refreshToken");
            }

            rateLimitService.recordLoginSuccess(loginDTO.getAccount());

            // 记录登录成功审计日志
            if (auditService != null) {
                auditService.logLogin(userId, maskAccount(loginDTO.getAccount()), clientIp, userAgent, true, null, sessionId);
            }

            return Result.success(result);
        } catch (InvalidCredentialsException ex) {
            rateLimitService.recordLoginFailure(loginDTO.getAccount(), clientIp);

            // 记录登录失败审计日志
            if (auditService != null) {
                auditService.logLogin(userId, maskAccount(loginDTO.getAccount()), clientIp, userAgent, false, "用户名或密码错误", null);
            }

            throw ex;
        }
    }

    /** 428 而不是 400：前端要能靠状态码区分「去拉验证码」和「密码错了」，
     *  不该去解析中文文案。428 经 CommonGlobalExceptionHandler 解析为
     *  PRECONDITION_REQUIRED，属 4xx，走 debug 日志分支，不带 Retry-After。 */
    private void requireImageCaptcha(LoginDTO loginDTO) {
        if (!StringUtils.hasText(loginDTO.getCaptchaId())
                || !StringUtils.hasText(loginDTO.getCaptchaAnswer())) {
            throw new BusinessException(428, "请完成图形验证");
        }
        if (!captchaService.verifyImageCaptcha(loginDTO.getCaptchaId(), loginDTO.getCaptchaAnswer())) {
            throw new BusinessException(428, "图形验证码错误或已过期，请重新获取");
        }
    }

    @PostMapping("/reset-send-code")
    public Result<String> sendResetCode(@Valid @RequestBody SendCodeDTO dto, HttpServletRequest request) {
        rateLimitService.checkSendCode(dto.getPhone(), clientIp(request), "reset");
        try {
            userService.sendResetPasswordCode(dto.getPhone());
        } catch (TaskRejectedException e) {
            throw new BusinessException(503, "验证码服务繁忙，请稍后重试");
        }
        return Result.successMessage("若该手机号已注册，验证码将发送至该号码");
    }

    @PostMapping("/reset-password")
    public Result<String> resetPassword(
            @Valid @RequestBody ResetPasswordDTO dto,
            HttpServletRequest request
    ) {
        rateLimitService.checkResetPassword(dto.getPhone(), clientIp(request));
        userService.resetPassword(dto, clientIp(request), request.getHeader("User-Agent"));
        return Result.successMessage("密码重置成功，请使用新密码登录");
    }

    @PostMapping("/refresh")
    public Result<Map<String, Object>> refresh(
            @CookieValue(name = "${foodorder.auth.refresh-token-cookie-name:refresh_token}", required = false) String refreshToken,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        validateOrigin(request);
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new BusinessException(401, "refresh token 缺失");
        }
        if (rateLimitService != null) {
            rateLimitService.checkRefresh(refreshToken, clientIp(request));
        }
        if (refreshTokenService == null) {
            throw new BusinessException(503, "刷新服务暂不可用");
        }

        Map<String, Object> rawResult = refreshTokenService.validateAndRefresh(refreshToken);
        if (rawResult == null) {
            throw new BusinessException(401, "refresh token 无效或已过期");
        }
        // Do not mutate a service-owned or immutable map while removing the rotated
        // credential and the internal session identifier from the public response.
        Map<String, Object> result = new java.util.HashMap<>(rawResult);

        // 记录刷新审计日志
        Long userId = (Long) result.get("userId");
        String sessionId = (String) result.get("sessionId");
        String clientIp = clientIp(request);
        String userAgent = request.getHeader("User-Agent");
        if (auditService != null) {
            auditService.logRefreshToken(userId, clientIp, userAgent, sessionId);
        }

        String rotatedRefreshToken = stringValue(result.remove("refreshToken"));
        if (rotatedRefreshToken != null) {
            writeRefreshTokenCookie(response, rotatedRefreshToken, refreshTokenExpiration);
        }

        // 移除 sessionId，不返回给前端
        result.remove("sessionId");

        return Result.success(result);
    }

    /** Backward-compatible overload for direct callers that do not need a response cookie. */
    public Result<Map<String, Object>> refresh(String refreshToken, HttpServletRequest request) {
        return refresh(refreshToken, request, null);
    }

    @PostMapping("/logout")
    public Result<String> logout(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @CookieValue(name = "${foodorder.auth.refresh-token-cookie-name:refresh_token}", required = false) String refreshToken,
            @RequestHeader(value = SecurityConstants.SESSION_ID_HEADER, required = false) String sessionId,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        validateOrigin(request);
        requireUserId(userId);
        if (rateLimitService != null) {
            rateLimitService.checkLogout(userId, refreshToken, clientIp(request));
        }

        // 吊销当前 refresh token（单设备登出）
        if (refreshToken != null && !refreshToken.isBlank()) {
            if (refreshTokenService != null) {
                refreshTokenService.revokeRefreshToken(refreshToken);
            }
        }

        // 只要网关透传了签名 JWT 中的 sid，就无条件吊销该会话。
        // refresh cookie 可能已经过期、被轮换，或因响应中断没有落地；
        // access token 不能因为 refresh 记录不存在而继续有效。
        if (StringUtils.hasText(sessionId) && sessionService != null) {
            sessionService.revokeSession(userId, sessionId);
        } else if (refreshToken == null || refreshToken.isBlank()) {
            // 没有 sid 的旧客户端无法精确定位设备，保留旧的全量吊销行为。
            tokenVersionService.bumpVersion(userId);
        }

        // 清除 refresh token cookie
        writeRefreshTokenCookie(response, "", 0);

        // 记录登出审计日志
        String clientIp = clientIp(request);
        String userAgent = request.getHeader("User-Agent");
        if (auditService != null) {
            auditService.logLogout(userId, clientIp, userAgent, sessionId, false);
        }

        log.info("用户登出（单设备）: userId={}", userId);
        return Result.successMessage("登出成功");
    }

    /** Backward-compatible overload for callers that do not send a session header. */
    public Result<String> logout(
            Long userId,
            String refreshToken,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        return logout(userId, refreshToken, null, request, response);
    }

    @PostMapping("/logout-all")
    public Result<String> logoutAll(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        validateOrigin(request);
        requireUserId(userId);
        if (rateLimitService != null) {
            rateLimitService.checkLogout(userId, null, clientIp(request));
        }

        // bump token version，使所有 JWT access token 失效
        tokenVersionService.bumpVersion(userId);

        // 清除 refresh token cookie
        writeRefreshTokenCookie(response, "", 0);

        // 记录登出审计日志
        String clientIp = clientIp(request);
        String userAgent = request.getHeader("User-Agent");
        if (auditService != null) {
            auditService.logLogout(userId, clientIp, userAgent, null, true);
        }

        log.info("用户登出（全部设备）: userId={}", userId);
        return Result.successMessage("已登出所有设备");
    }

    /** Backward-compatible overload for the old all-token invalidation behavior. */
    public Result<String> logout(Long userId) {
        requireUserId(userId);
        tokenVersionService.bumpVersion(userId);
        return Result.successMessage("登出成功");
    }

    @GetMapping("/sessions")
    public Result<List<SessionVO>> getSessions(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            HttpServletRequest request
    ) {
        requireUserId(userId);
        if (rateLimitService != null) {
            rateLimitService.checkSessionRead(userId, clientIp(request));
        }
        if (sessionService == null) {
            throw new BusinessException(503, "会话服务暂不可用");
        }
        return Result.success(sessionService.listSessions(userId));
    }

    /** Backward-compatible overload for direct callers without an HTTP request. */
    public Result<List<SessionVO>> getSessions(Long userId) {
        requireUserId(userId);
        if (sessionService == null) {
            throw new BusinessException(503, "会话服务暂不可用");
        }
        return Result.success(sessionService.listSessions(userId));
    }

    @DeleteMapping("/sessions/{sessionId}")
    public Result<String> revokeSession(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable String sessionId,
            HttpServletRequest request
    ) {
        validateOrigin(request);
        requireUserId(userId);
        if (sessionService == null) {
            throw new BusinessException(503, "会话服务暂不可用");
        }
        if (rateLimitService != null) {
            rateLimitService.checkLogout(userId, null, clientIp(request));
        }
        sessionService.revokeSession(userId, sessionId);
        return Result.successMessage("设备已登出");
    }

    /** Backward-compatible overload for direct callers without an HTTP request. */
    public Result<String> revokeSession(Long userId, String sessionId) {
        requireUserId(userId);
        if (sessionService == null) {
            throw new BusinessException(503, "会话服务暂不可用");
        }
        sessionService.revokeSession(userId, sessionId);
        return Result.successMessage("设备已登出");
    }

    @DeleteMapping("/sessions/all")
    public Result<String> revokeAllOtherSessions(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.SESSION_ID_HEADER, required = false) String currentSessionId,
            HttpServletRequest request
    ) {
        validateOrigin(request);
        requireUserId(userId);
        if (!StringUtils.hasText(currentSessionId)) {
            throw new BusinessException("缺少当前会话");
        }
        if (sessionService == null) {
            throw new BusinessException(503, "会话服务暂不可用");
        }
        if (rateLimitService != null) {
            rateLimitService.checkLogout(userId, null, clientIp(request));
        }
        sessionService.revokeAllOtherSessions(userId, currentSessionId);
        return Result.successMessage("其他设备已登出");
    }

    /** Backward-compatible overload for direct callers without an HTTP request. */
    public Result<String> revokeAllOtherSessions(Long userId, String currentSessionId) {
        requireUserId(userId);
        if (!StringUtils.hasText(currentSessionId)) {
            throw new BusinessException("缺少当前会话");
        }
        if (sessionService == null) {
            throw new BusinessException(503, "会话服务暂不可用");
        }
        sessionService.revokeAllOtherSessions(userId, currentSessionId);
        return Result.successMessage("其他设备已登出");
    }

    @GetMapping("/login-history")
    public Result<Page<LoginHistoryVO>> getLoginHistory(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            HttpServletRequest request
    ) {
        requireUserId(userId);
        if (rateLimitService != null) {
            rateLimitService.checkSessionRead(userId, clientIp(request));
        }
        if (auditService == null) {
            throw new BusinessException(503, "审计服务暂不可用");
        }
        int normalizedPage = (int) com.foodorder.common.web.PageSupport.current(page);
        int normalizedSize = (int) com.foodorder.common.web.PageSupport.size(size);
        return Result.success(auditService.queryLoginHistory(userId, normalizedPage, normalizedSize));
    }

    /** Backward-compatible overload for direct callers without an HTTP request. */
    public Result<Page<LoginHistoryVO>> getLoginHistory(Long userId, int page, int size) {
        requireUserId(userId);
        if (auditService == null) {
            throw new BusinessException(503, "审计服务暂不可用");
        }
        int normalizedPage = (int) com.foodorder.common.web.PageSupport.current(page);
        int normalizedSize = (int) com.foodorder.common.web.PageSupport.size(size);
        return Result.success(auditService.queryLoginHistory(userId, normalizedPage, normalizedSize));
    }

    private void writeRefreshTokenCookie(HttpServletResponse response, String value, long maxAgeMillis) {
        if (response == null) {
            return;
        }
        ResponseCookie cookie = ResponseCookie.from(refreshTokenCookieName, value)
                .httpOnly(true)
                .secure(refreshTokenCookieSecure)
                .path(refreshTokenCookiePath)
                .sameSite(refreshTokenCookieSameSite)
                .maxAge(Duration.ofMillis(Math.max(0L, maxAgeMillis)))
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private void validateOrigin(HttpServletRequest request) {
        if (originValidator != null) {
            originValidator.validate(request);
        }
    }

    private String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private String maskAccount(String account) {
        if (account != null && account.matches("^1\\d{10}$")) {
            return account.substring(0, 3) + "****" + account.substring(7);
        }
        return account;
    }

    private String clientIp(HttpServletRequest request) {
        String trustedClientIp = request.getHeader(SecurityConstants.CLIENT_IP_HEADER);
        if (StringUtils.hasText(trustedClientIp)) {
            return trustedClientIp.trim();
        }
        String remoteAddr = request.getRemoteAddr();
        return StringUtils.hasText(remoteAddr) ? remoteAddr : "0.0.0.0";
    }
}
