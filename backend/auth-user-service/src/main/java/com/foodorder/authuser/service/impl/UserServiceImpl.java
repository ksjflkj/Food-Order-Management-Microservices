package com.foodorder.authuser.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.foodorder.authuser.dto.LoginDTO;
import com.foodorder.authuser.dto.PasswordChangeDTO;
import com.foodorder.authuser.dto.PhoneUpdateDTO;
import com.foodorder.authuser.dto.RegisterDTO;
import com.foodorder.authuser.dto.ResetPasswordDTO;
import com.foodorder.authuser.dto.UserUpdateDTO;
import com.foodorder.authuser.entity.User;
import com.foodorder.authuser.exception.InvalidCredentialsException;
import com.foodorder.authuser.mapper.UserMapper;
import com.foodorder.authuser.security.JwtUtils;
import com.foodorder.authuser.service.AuthAuditService;
import com.foodorder.authuser.service.CaptchaService;
import com.foodorder.authuser.service.DeviceInfoParser;
import com.foodorder.authuser.service.RefreshTokenService;
import com.foodorder.authuser.service.UserSummaryCache;
import com.foodorder.authuser.service.UserService;
import com.foodorder.authuser.vo.UserInfoVO;
import com.foodorder.authuser.vo.UserSummaryVO;
import com.foodorder.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@Slf4j
public class UserServiceImpl implements UserService {
    // 认证事件审计：登录成败、改密、提权在此之前零日志，爆破与盗号排障无据可查。
    // 密码绝不上日志；账号若是手机号按 138****1234 掩码，保持「日志无明文手机号」的既有约定。
    private static final java.util.regex.Pattern PHONE_LIKE = java.util.regex.Pattern.compile("^1\\d{10}$");

    /**
     * 账号不存在时用来消耗一次 KDF 的占位哈希，抵掉登录路径的时序侧信道。
     *
     * <p>没有它两条失败路径的耗时差两个数量级：账号不存在直接抛异常（~1ms），账号存在但密码
     * 错要先跑完 BCrypt cost 10（~100ms）。两者文案都是「用户名或密码错误」，但攻击者拿响应
     * 时间就能把它们分开，统一文案的防枚举意图当场失效。而且枚举时每个账号名只需发 1 次请求，
     * 账号+IP 限流和账号级锁定都按账号分桶、恒不触发，只有 IP 维度在计价。
     *
     * <p>cost 必须跟住 {@code SecurityConfig} 里 BCryptPasswordEncoder 的默认值（10），
     * 否则占位路径与真实路径的耗时重新分叉，补偿就是假的。改了 encoder 的 cost 而忘了同步
     * 这个常量会让 {@code timingGuardHashCostMatchesConfiguredEncoder...} 那条单测直接红。
     *
     * <p>对应明文是一个丢弃掉的 32 字节随机串，未落盘也未录入任何记录。不能拿
     * 公开测试向量（如 Spring 文档里 {@code "password"} 的那个哈希）：虽然比较结果不参与
     * 判定，但已知明文会让日志与堆转储里的这串字符变得可解释，没必要给自己埋这个歧义。
     */
    private static final String TIMING_GUARD_HASH =
            "$2a$10$HbMf8Z3GxkUsLmI62iB/1.FI7mY8UKWnVd7wsZyPQWsgfu3GJitZe";

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtils jwtUtils;
    private final CaptchaService captchaService;
    private final TokenVersionServiceImpl tokenVersionService;
    private final UserSummaryCache summaryCache;
    private final AuthAuditService auditService;
    private final RefreshTokenService refreshTokenService;
    private final DeviceInfoParser deviceInfoParser;

    public UserServiceImpl(
            UserMapper userMapper,
            PasswordEncoder passwordEncoder,
            JwtUtils jwtUtils,
            CaptchaService captchaService,
            TokenVersionServiceImpl tokenVersionService
    ) {
        this(userMapper, passwordEncoder, jwtUtils, captchaService, tokenVersionService, null, null, null, null);
    }

    /**
     * Compatibility constructor for callers that enabled the summary cache before
     * authentication audit and refresh-token dependencies were introduced.
     */
    public UserServiceImpl(
            UserMapper userMapper,
            PasswordEncoder passwordEncoder,
            JwtUtils jwtUtils,
            CaptchaService captchaService,
            TokenVersionServiceImpl tokenVersionService,
            UserSummaryCache summaryCache
    ) {
        this(userMapper, passwordEncoder, jwtUtils, captchaService, tokenVersionService,
                summaryCache, null, null, null);
    }

    // 摘要缓存作为可空依赖：既有单测用上面的五参构造器，缓存行为可整体关闭
    @Autowired
    public UserServiceImpl(
            UserMapper userMapper,
            PasswordEncoder passwordEncoder,
            JwtUtils jwtUtils,
            CaptchaService captchaService,
            TokenVersionServiceImpl tokenVersionService,
            UserSummaryCache summaryCache,
            AuthAuditService auditService,
            RefreshTokenService refreshTokenService,
            DeviceInfoParser deviceInfoParser
    ) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtils = jwtUtils;
        this.captchaService = captchaService;
        this.tokenVersionService = tokenVersionService;
        this.summaryCache = summaryCache;
        this.auditService = auditService;
        this.refreshTokenService = refreshTokenService;
        this.deviceInfoParser = deviceInfoParser;
    }

    @Override
    public void register(RegisterDTO registerDTO) {
        register(registerDTO, "0.0.0.0", null);
    }

    @Override
    public void register(RegisterDTO registerDTO, String ip, String userAgent) {
        if (!captchaService.verifyCode(registerDTO.getPhone(), registerDTO.getCode())) {
            throw new BusinessException("验证码错误或已过期");
        }

        User existingUser = userMapper.selectOne(
                new LambdaQueryWrapper<User>().eq(User::getUsername, registerDTO.getUsername())
        );
        if (existingUser != null) {
            throw new BusinessException("注册信息已存在，请更换用户名或手机号");
        }

        User phoneUser = userMapper.selectOne(
                new LambdaQueryWrapper<User>().eq(User::getPhone, registerDTO.getPhone())
        );
        if (phoneUser != null) {
            throw new BusinessException("注册信息已存在，请更换用户名或手机号");
        }

        User user = new User();
        user.setUsername(registerDTO.getUsername());
        user.setPassword(passwordEncoder.encode(registerDTO.getPassword()));
        user.setPhone(registerDTO.getPhone());
        user.setEmail(registerDTO.getEmail());
        user.setRole("USER");
        user.setStatus(1);

        try {
            userMapper.insert(user);
        } catch (DuplicateKeyException ex) {
            // 上面的存在性预检在并发下会同时通过（TOCTOU），唯一索引才是最终防线。
            // 未捕获时会以 500 暴露给调用方；这里转成与预检一致的业务提示。
            throw new BusinessException(duplicateRegisterMessage(ex));
        }
        log.info("新用户注册: userId={}, username={}", user.getId(), user.getUsername());
        // 自增 id 可能曾被遍历并写入空值墓碑；注册成功后清掉，避免摘要接口短时报"用户不存在"
        if (summaryCache != null) {
            summaryCache.evict(user.getId());
        }
        // 记录注册审计日志
        if (auditService != null) {
            auditService.logRegister(user.getId(), ip == null ? "0.0.0.0" : ip, userAgent);
        }
    }

    /**
     * 对占位哈希做一次真实的 matches，把 BCrypt 的耗时补到「账号不存在」这条路径上。
     *
     * <p>比较结果刻意丢弃：调用方无条件抛 {@link InvalidCredentialsException}，占位明文撞上
     * 真实口令也不改变任何行为。不必担心这次调用被 JIT 当死代码消除——BCrypt 要跑 2^cost 次
     * 数据相关迭代并反复分配数组，HotSpot 不会消掉这种循环。
     */
    private void consumeTimingGuard(String rawPassword) {
        passwordEncoder.matches(rawPassword == null ? "" : rawPassword, TIMING_GUARD_HASH);
    }

    /**
     * 登录账号可能是用户名也可能是手机号；手机号按 138****1234 掩码后才能入日志。
     */
    private String maskAccount(String account) {
        if (account != null && PHONE_LIKE.matcher(account).matches()) {
            return account.substring(0, 3) + "****" + account.substring(7);
        }
        return account;
    }

    // uk_username / uk_phone 冲突映射为对应提示；无法识别时给通用提示，避免泄漏底层索引细节。
    private String duplicateRegisterMessage(DuplicateKeyException ex) {
        String cause = ex.getMessage() == null ? "" : ex.getMessage();
        if (cause.contains("uk_phone")) {
            return "该手机号已被注册";
        }
        if (cause.contains("uk_username")) {
            return "用户名已存在";
        }
        return "注册信息已存在，请更换用户名或手机号";
    }

    @Override
    @Transactional(rollbackFor = Exception.class, timeout = 5)
    public Map<String, Object> login(LoginDTO loginDTO) {
        return login(loginDTO, "0.0.0.0", null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class, timeout = 5)
    public Map<String, Object> login(LoginDTO loginDTO, String ip, String userAgent) {
        String account = loginDTO.getAccount();

        // 手机号格式的账号只查 phone 列，避免与可能的同形 username 碰撞；
        // 否则只查 username，堵掉影子账号登录。
        // 持有共享行锁直到签发完成：密码/角色/状态更新与 Redis 版本递增同处其写事务中，
        // 普通快照读会在该事务提交前读到旧身份，再配上新版本签发仍有效的凭据。
        // 共享锁允许同账号并发登录；事务超时同时限制等待凭据写事务的 SQL 查询。
        User user;
        if (PHONE_LIKE.matcher(account).matches()) {
            user = userMapper.selectOne(
                    new LambdaQueryWrapper<User>().eq(User::getPhone, account).last("FOR SHARE")
            );
        } else {
            user = userMapper.selectOne(
                    new LambdaQueryWrapper<User>().eq(User::getUsername, account).last("FOR SHARE")
            );
        }

        if (user == null) {
            // 先补一次等价的哈希比较再抛，让「账号不存在」与「密码错误」耗时同阶。
            consumeTimingGuard(loginDTO.getPassword());
            log.warn("登录失败-账号不存在: account={}", maskAccount(account));
            throw new InvalidCredentialsException();
        }
        if (!passwordEncoder.matches(loginDTO.getPassword(), user.getPassword())) {
            log.warn("登录失败-密码错误: userId={}, account={}", user.getId(), maskAccount(account));
            throw new InvalidCredentialsException();
        }
        if (user.getStatus() == null || user.getStatus() != 1) {
            log.warn("登录失败-账号已禁用: userId={}, account={}", user.getId(), maskAccount(account));
            throw new BusinessException("账号已被禁用");
        }

        long tokenVersion = tokenVersionService.currentVersion(user.getId());

        // 先生成会话 ID，再把它写入 access token；旧构造器仍走四参数重载，
        // 保证不启用 refresh token 的旧调用方继续保持原有 JWT 形态。
        String sessionId = java.util.UUID.randomUUID().toString();
        boolean sessionAware = refreshTokenService != null && deviceInfoParser != null;
        String token = sessionAware
                ? jwtUtils.generateToken(user.getId(), user.getUsername(), user.getRole(), tokenVersion, sessionId)
                : jwtUtils.generateToken(user.getId(), user.getUsername(), user.getRole(), tokenVersion);

        // 生成 refresh token
        String refreshToken = null;
        if (sessionAware) {
            java.util.Map<String, Object> deviceInfo = deviceInfoParser.parse(userAgent);
            refreshToken = refreshTokenService.generateRefreshToken(
                    user.getId(), sessionId, deviceInfo, ip == null ? "0.0.0.0" : ip);
        }

        Map<String, Object> result = new HashMap<>();
        result.put("token", token);
        result.put("userId", user.getId());
        result.put("username", user.getUsername());
        result.put("role", user.getRole());
        result.put("sessionId", sessionId);
        if (refreshToken != null) {
            result.put("refreshToken", refreshToken);
        }

        log.info("登录成功: userId={}, role={}, sessionId={}", user.getId(), user.getRole(), sessionId);
        return result;
    }

    @Override
    public UserInfoVO getCurrentUserInfo(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }

        return UserVoMapper.INSTANCE.toUserInfoVO(user);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateUserInfo(Long userId, UserUpdateDTO dto) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }

        if (dto.getNickname() == null && dto.getEmail() == null && dto.getAvatar() == null) {
            return;
        }
        // 仅写资料字段，旧快照中的密码、角色和禁用状态不能覆盖并发安全变更。
        User profileUpdate = new User();
        profileUpdate.setId(userId);

        if (dto.getNickname() != null) {
            profileUpdate.setNickname(dto.getNickname());
        }
        if (dto.getEmail() != null) {
            profileUpdate.setEmail(dto.getEmail());
        }
        if (dto.getAvatar() != null) {
            profileUpdate.setAvatar(dto.getAvatar());
        }

        userMapper.updateById(profileUpdate);
        // 昵称/头像进入跨服务摘要缓存，提交后失效（提交前删会被并发读立即回填旧值）
        if (summaryCache != null) {
            summaryCache.evict(userId);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void changePassword(Long userId, PasswordChangeDTO dto) {
        changePassword(userId, dto, "0.0.0.0", null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void changePassword(Long userId, PasswordChangeDTO dto, String ip, String userAgent) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        if (!passwordEncoder.matches(dto.getOldPassword(), user.getPassword())) {
            throw new BusinessException("原密码错误");
        }

        User passwordUpdate = new User();
        passwordUpdate.setId(userId);
        passwordUpdate.setPassword(passwordEncoder.encode(dto.getNewPassword()));
        userMapper.updateById(passwordUpdate);
        tokenVersionService.bumpVersion(userId);

        // 吊销所有 refresh token
        if (refreshTokenService != null) {
            refreshTokenService.revokeAllRefreshTokens(userId);
        }

        if (auditService != null) {
            auditService.logPasswordChange(userId, ip == null ? "0.0.0.0" : ip, userAgent);
        }

        log.info("用户修改密码: userId={}", userId);
    }

    @Override
    public void sendPhoneCode(String phone) {
        User existingUser = userMapper.selectOne(
                new LambdaQueryWrapper<User>().eq(User::getPhone, phone)
        );
        if (existingUser != null) {
            throw new BusinessException("该手机号已被绑定");
        }

        captchaService.sendCode(phone);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updatePhone(Long userId, PhoneUpdateDTO dto) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        if (user.getPhone() == null || !user.getPhone().equals(dto.getOldPhone())) {
            throw new BusinessException("原手机号不正确");
        }
        if (!captchaService.verifyCode(dto.getPhone(), dto.getCode())) {
            throw new BusinessException("验证码错误或已过期");
        }

        // 同为预检；并发换绑到同一手机号时由 uk_phone 兜底。
        User phoneUser = userMapper.selectOne(
                new LambdaQueryWrapper<User>().eq(User::getPhone, dto.getPhone())
        );
        if (phoneUser != null && !phoneUser.getId().equals(user.getId())) {
            throw new BusinessException("该手机号已被其他用户绑定");
        }

        // 只更新 phone 列，避免整行回写覆盖并发的角色提升/状态变更等修改。
        User phoneUpdate = new User();
        phoneUpdate.setId(user.getId());
        phoneUpdate.setPhone(dto.getPhone());
        try {
            userMapper.updateById(phoneUpdate);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException("该手机号已被其他用户绑定");
        }
    }

    @Override
    public UserSummaryVO getUserSummary(Long userId) {
        if (summaryCache != null) {
            UserSummaryCache.Lookup lookup = summaryCache.loadAll(List.of(userId)).get(userId);
            if (lookup instanceof UserSummaryCache.Lookup.Hit hit) {
                return hit.user();
            }
            if (lookup instanceof UserSummaryCache.Lookup.Absent) {
                throw new BusinessException("用户不存在");
            }
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            if (summaryCache != null) {
                summaryCache.storeMissing(List.of(userId));
            }
            throw new BusinessException("用户不存在");
        }
        UserSummaryVO vo = UserVoMapper.INSTANCE.toUserSummaryVO(user);
        if (summaryCache != null) {
            summaryCache.store(Map.of(userId, vo));
        }
        return vo;
    }

    @Override
    public List<UserSummaryVO> listUserSummaries(List<Long> userIds) {
        List<Long> ids = normalizeSummaryIds(userIds);
        if (ids.isEmpty()) {
            return List.of();
        }
        // 批量 cache-aside：命中的直接用，墓碑确认不存在的跳过，只有 Miss 才回源
        Map<Long, UserSummaryCache.Lookup> cached =
                summaryCache == null ? Map.of() : summaryCache.loadAll(ids);
        Map<Long, UserSummaryVO> result = new LinkedHashMap<>();
        List<Long> pending = new ArrayList<>();
        for (Long id : ids) {
            UserSummaryCache.Lookup lookup = cached.get(id);
            if (lookup instanceof UserSummaryCache.Lookup.Hit hit) {
                result.put(id, hit.user());
            } else if (!(lookup instanceof UserSummaryCache.Lookup.Absent)) {
                pending.add(id);
            }
        }
        if (!pending.isEmpty()) {
            List<User> users = userMapper.selectSummariesByIds(pending);
            Map<Long, UserSummaryVO> backfill = new LinkedHashMap<>();
            Set<Long> found = new HashSet<>();
            for (User user : users) {
                found.add(user.getId());
                UserSummaryVO vo = new UserSummaryVO();
                vo.setId(user.getId());
                vo.setUsername(user.getUsername());
                vo.setNickname(user.getNickname());
                vo.setAvatar(user.getAvatar());
                backfill.put(user.getId(), vo);
                result.put(user.getId(), vo);
            }
            if (summaryCache != null) {
                if (!backfill.isEmpty()) {
                    summaryCache.store(backfill);
                }
                List<Long> missing = pending.stream().filter(id -> !found.contains(id)).toList();
                if (!missing.isEmpty()) {
                    summaryCache.storeMissing(missing);
                }
            }
        }
        return List.copyOf(result.values());
    }

    private List<Long> normalizeSummaryIds(List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return List.of();
        }
        if (userIds.size() > UserService.MAX_SUMMARY_BATCH_SIZE) {
            throw new BusinessException("用户ID数量不能超过" + UserService.MAX_SUMMARY_BATCH_SIZE + "个");
        }
        for (Long userId : userIds) {
            if (userId == null || userId <= 0) {
                throw new BusinessException("用户ID必须为正数");
            }
        }
        return userIds.stream().distinct().toList();
    }

    @Override
    public Long countUsers() {
        return userMapper.selectCount(null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void promoteToMerchant(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        // 已是商家则幂等返回；管理员不降级，避免误覆盖更高权限。
        if ("MERCHANT".equals(user.getRole()) || "ADMIN".equals(user.getRole())) {
            return;
        }
        User roleUpdate = new User();
        roleUpdate.setId(userId);
        roleUpdate.setRole("MERCHANT");
        userMapper.updateById(roleUpdate);
        // 提升角色后原有 USER 令牌需失效，商家须重新登录换取带 MERCHANT 角色的令牌。
        tokenVersionService.bumpVersion(userId);
        log.info("用户提升为商家: userId={}", userId);
    }

    @Override
    @Async("verificationCodeExecutor")
    public void sendRegisterCode(String phone) {
        User existingUser = userMapper.selectOne(
                new LambdaQueryWrapper<User>().eq(User::getPhone, phone)
        );
        if (existingUser == null) {
            captchaService.sendCode(phone);
        }
    }

    @Override
    @Async("verificationCodeExecutor")
    public void sendResetPasswordCode(String phone) {
        User existingUser = userMapper.selectOne(
                new LambdaQueryWrapper<User>().eq(User::getPhone, phone)
        );
        if (existingUser != null) {
            captchaService.sendCode(phone);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void resetPassword(ResetPasswordDTO resetPasswordDTO) {
        resetPassword(resetPasswordDTO, "0.0.0.0", null);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void resetPassword(ResetPasswordDTO resetPasswordDTO, String ip, String userAgent) {
        if (!captchaService.verifyCode(resetPasswordDTO.getPhone(), resetPasswordDTO.getCode())) {
            throw new BusinessException("验证码错误或已过期，请重新获取");
        }

        User user = userMapper.selectOne(
                new LambdaQueryWrapper<User>().eq(User::getPhone, resetPasswordDTO.getPhone())
        );
        if (user == null) {
            throw new BusinessException("用户不存在");
        }

        User passwordUpdate = new User();
        passwordUpdate.setId(user.getId());
        passwordUpdate.setPassword(passwordEncoder.encode(resetPasswordDTO.getNewPassword()));
        userMapper.updateById(passwordUpdate);
        tokenVersionService.bumpVersion(user.getId());

        // 吊销所有 refresh token
        if (refreshTokenService != null) {
            refreshTokenService.revokeAllRefreshTokens(user.getId());
        }

        if (auditService != null) {
            auditService.logPasswordReset(user.getId(), ip == null ? "0.0.0.0" : ip, userAgent);
        }

        log.info("用户重置密码(验证码渠道): userId={}", user.getId());
    }
}
