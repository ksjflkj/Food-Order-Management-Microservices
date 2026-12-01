package com.foodorder.authuser.service.impl;

import com.foodorder.common.exception.BusinessException;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.List;
import java.util.HexFormat;
import java.util.Locale;

@Service
public class AuthRateLimitServiceImpl {
    private static final Duration WINDOW = Duration.ofMinutes(1);
    private static final int LOGIN_LIMIT = 5;
    private static final int CODE_LIMIT = 3;
    private static final int CODE_PHONE_DAILY_LIMIT = 10;
    private static final Duration CODE_PHONE_DAILY_WINDOW = Duration.ofHours(24);
    private static final int GUEST_TOKEN_LIMIT = 20;

    /**
     * 纯 IP 维度的登录/验证码额度。
     *
     * <p>为什么必须单独有这一层：登录的既有额度键是 {@code 账号+IP}，验证码是 {@code 手机号+IP}。
     * 攻击者只要每次换一个账号名（或手机号），每个键都停在计数 1，永远撞不到阈值——
     * 单 IP 每分钟能合法通过成千上万次，每次都是一次 Redis INCR + 一次 DB 查询。
     * 账号级锁定同样按账号分桶，一样绕过。这条 IP 维度是唯一能对「撒网式换账号」计价的键。
     *
     * <p>阈值按「人的操作速率」定，不按攻击者的：一个出口 IP（公司/NAT）后面同时有几十人
     * 登录是正常的，每分钟 30 次留足余量；而撒网攻击的量级是它的百倍以上。
     * 验证码更严（10/分钟），因为每条短信都是真金白银，且正常人不会在一分钟内换 10 个手机号。
     *
     * <p>注意这层的有效性取决于 {@code X-Client-IP} 是真实客户端 IP。网关在代理后面而
     * {@code GATEWAY_AUTH_TRUSTED_PROXY_CIDRS} 没配时，所有请求会共用一个 IP，
     * 这一层会误伤——那个配置项因此是硬性要求，见网关侧的启动校验。
     */
    private static final int LOGIN_IP_LIMIT = 30;
    private static final int SEND_CODE_IP_LIMIT = 10;
    private static final int REGISTER_IP_LIMIT = 5;
    private static final int REGISTER_PHONE_LIMIT = 3;
    private static final int RESET_PASSWORD_IP_LIMIT = 5;
    private static final int RESET_PASSWORD_PHONE_LIMIT = 3;
    private static final int REFRESH_IP_LIMIT = 60;
    private static final int REFRESH_TOKEN_LIMIT = 30;
    private static final int LOGOUT_IP_LIMIT = 30;
    private static final int LOGOUT_USER_LIMIT = 30;
    private static final int SESSION_READ_IP_LIMIT = 120;
    private static final int SESSION_READ_USER_LIMIT = 60;
    private static final String PROTECTION_UNAVAILABLE_MESSAGE =
            "认证保护服务暂时不可用，请稍后重试";

    private static final DefaultRedisScript<String> INCREMENT_WITH_TTL_SCRIPT = new DefaultRedisScript<>("""
            local current = redis.call('INCR', KEYS[1])
            local ttl = redis.call('PTTL', KEYS[1])
            if ARGV[2] == '1' or ttl < 0 then
                redis.call('PEXPIRE', KEYS[1], ARGV[1])
            end
            return tostring(current) .. '|' .. tostring(redis.call('PTTL', KEYS[1]))
            """, String.class);
    private static final DefaultRedisScript<String> READ_AND_REPAIR_TTL_SCRIPT = new DefaultRedisScript<>("""
            local value = redis.call('GET', KEYS[1])
            if not value then
                return ''
            end
            local ttl = redis.call('PTTL', KEYS[1])
            if ttl < 0 then
                redis.call('PEXPIRE', KEYS[1], ARGV[1])
            end
            return value .. '|' .. tostring(redis.call('PTTL', KEYS[1]))
            """, String.class);

    /**
     * IP 维度失败账号跟踪：写入 SET、限上界、固定窗口。
     * KEYS[1]: rate-limit:ip-accounts:<ip-sha256>
     * ARGV[1]: 窗口毫秒数
     * ARGV[2]: 账号 hash (SHA-256)
     * ARGV[3]: 集合上限（IP_CHALLENGE_THRESHOLD）
     * 返回: "当前集合大小|剩余 TTL 毫秒"（集合满时也写入但大小封顶不变）
     */
    private static final DefaultRedisScript<String> TRACK_IP_ACCOUNT_SCRIPT = new DefaultRedisScript<>("""
            local size = redis.call('SCARD', KEYS[1])
            if size < tonumber(ARGV[3]) then
                redis.call('SADD', KEYS[1], ARGV[2])
                size = redis.call('SCARD', KEYS[1])
            else
                redis.call('SADD', KEYS[1], ARGV[2])
            end
            local ttl = redis.call('PTTL', KEYS[1])
            if ttl < 0 then
                redis.call('PEXPIRE', KEYS[1], ARGV[1])
            end
            return tostring(size) .. '|' .. tostring(redis.call('PTTL', KEYS[1]))
            """, String.class);

    /**
     * IP 维度失败账号数读取：仅读不写，修复缺失 TTL。
     * KEYS[1]: rate-limit:ip-accounts:<ip-sha256>
     * ARGV[1]: 窗口毫秒数
     * 返回: "集合大小|剩余 TTL 毫秒"（键不存在返回 "0|窗口毫秒数"）
     */
    private static final DefaultRedisScript<String> READ_IP_ACCOUNT_COUNT_SCRIPT = new DefaultRedisScript<>("""
            local exists = redis.call('EXISTS', KEYS[1])
            if exists == 0 then
                return '0|' .. ARGV[1]
            end
            local size = redis.call('SCARD', KEYS[1])
            local ttl = redis.call('PTTL', KEYS[1])
            if ttl < 0 then
                redis.call('PEXPIRE', KEYS[1], ARGV[1])
                ttl = tonumber(ARGV[1])
            end
            return tostring(size) .. '|' .. tostring(ttl)
            """, String.class);

    /**
     * 账号级锁定：账号+IP 限流挡不住代理池换 IP 对同一账号的持续爆破
     * （每个新 IP 都有独立的 5 次/分钟额度）。失败计数只按账号维度累计，
     * 达到阈值后所有 IP 一并拒绝——攻击者的换 IP 成本不再为零。
     */
    private static final Duration ACCOUNT_LOCK_WINDOW = Duration.ofMinutes(15);
    private static final int ACCOUNT_FAILURE_LIMIT = 10;
    private static final String ACCOUNT_LOCKED_MESSAGE =
            "登录失败次数过多，账号已临时锁定，请15分钟后再试";

    /** 账号维度：失败达到这个数就要求图形验证码。取 3 是因为真人连错 3 次已经不常见，
     *  而这时距离 ACCOUNT_FAILURE_LIMIT(10) 还有余量，够用户解验证码后重试。 */
    static final int ACCOUNT_CHALLENGE_THRESHOLD = 3;

    /**
     * IP 维度：该 IP 近期失败过的**不同账号名个数**达到这个数就要求图形验证码。
     *
     * <p>为什么必须有这一条：账号维度的键只含账号，撒网换名时每个键都停在 0，
     * 门槛结构上看不见它——而「编造账号名打 BCrypt」正是本方案要堵的缺口 2。
     * 这个键只含 IP，换名字对它无效。
     *
     * <p><b>为什么计「不同账号名个数」而不是「失败次数」</b>：本类
     * {@code LOGIN_IP_LIMIT} 的注释已经把「一个出口 IP 后面几十人、每分钟 30 次登录
     * 属正常」当作基线。按这个基线，15 分钟的正常登录量可达 450 次，
     * 任何个位数百分比的口令输错率都会产出 10 次以上失败——也就是说按总失败次数计，
     * 任何个位数阈值都落在本仓自己认定的**正常**流量区间内，不是落在攻击区间。
     * 而「不同账号名个数」恰好是两种流量的分水岭：撒网攻击的账号名几乎不重复
     * （名字个数 ≈ 请求数），NAT 后面的真人各自反复输错自己那一个账号
     * （名字个数 ≈ 输错的人数，与请求数无关）。这个指标不需要猜真人的输错率。
     *
     * <p>取 20：一个百人 NAT 在 15 分钟内有 20 个不同的人各输错一次已经不常见，
     * 而撒网攻击要绕过它就只能把账号名压到 19 个以内——那样每个名字都会在 3 次失败后
     * 被账号维度接管（见 {@code ACCOUNT_CHALLENGE_THRESHOLD}），两个维度在这里合拢：
     * 名字少则账号维度管，名字多则 IP 维度管，中间没有可以无上界利用的缝：
     * 最优规避策略下的残余额度是每 IP 每 15 分钟 19 × 3 + 1 = 58 次免费 BCrypt
     * （两个维度的判定都读本次请求之前的状态、各多放行一次；IP 维度的那次是
     * 第 20 个名字的第一次请求，此时集合里还只有 19 个成员，读到 19 也放行）。
     */
    static final int IP_CHALLENGE_THRESHOLD = 20;

    /**
     * 出图接口的 IP 限流（窗口由 check 内部的 WINDOW 定，不是入参）。
     *
     * <p>必须**严格大于** {@code LOGIN_IP_LIMIT}(30)，不能相等：验证码模式下一次登录
     * 消耗一张图，若两个额度相等则同时见底；而「账号/密码超长」那类 {@code @Valid} 400
     * 在进入方法体前就被拒、不消耗 login 额度，却会让前端按约定换一张图——
     * 出图额度因此会先于登录额度耗尽。留出余量避免真人在还能登录时先拿不到图。
     */
    private static final int CAPTCHA_IMAGE_IP_LIMIT = 60;

    /**
     * IP 维度的窗口。与 ACCOUNT_LOCK_WINDOW 同为 15 分钟，但**单独声明**：
     * 两者语义不同（一个管挑战、一个管锁定），共用常量会让将来只调一个时误伤另一个。
     *
     * <p>**这是固定窗口，不是滑动窗口**——写入时只在键没有 TTL 时才 PEXPIRE。
     * 账号维度敢滑动是因为它有天花板：撞到 ACCOUNT_FAILURE_LIMIT 就锁定，
     * 锁定期内 checkAccountNotLocked 直接拒绝、不再产生新失败，所以计数必然停止刷新
     * （本类 recordLoginFailure 的注释就是这个论证）。IP 维度**没有**这个天花板：
     * 它只挑战不锁定，被挑战的 IP 仍在源源不断产生失败。若照抄滑动写法，
     * 一个活跃 IP 会永远刷新自己的 TTL，挑战再也不会结束——窗口从该 IP 第一次失败
     * 起算 15 分钟、期间不因新失败而延长，所以 IP 维度的挑战最长 15 分钟。
     */
    static final Duration IP_FAILURE_WINDOW = Duration.ofMinutes(15);

    private final StringRedisTemplate redisTemplate;

    public AuthRateLimitServiceImpl(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * 账号+IP 维度先判，IP 维度后判。
     *
     * <p>顺序是有意的：定点爆破同一账号时，先撞到的应该是账号维度，此时不该再消耗
     * 该 IP 的撒网额度（否则一个被爆破的账号会把同 IP 正常用户的额度一起烧掉）。
     * 反过来撒网换账号时，账号维度恒不触发，IP 维度是唯一的挡板。
     */
    public void checkLogin(String account, String clientIp) {
        check("login", canonicalizeAccount(account) + ":" + clientIp,
                LOGIN_LIMIT, "登录尝试过于频繁，请稍后再试");
        check("login:ip", clientIp, LOGIN_IP_LIMIT, "当前网络登录尝试过于频繁，请稍后再试");
    }

    /** 账号已锁定时拒绝登录。Redis 不可用时与既有限流一致 fail-closed。
     *  返回失败计数，供调用方判断是否需要图形验证码。 */
    public long checkAccountNotLocked(String account) {
        try {
            String raw = redisTemplate.execute(
                    READ_AND_REPAIR_TTL_SCRIPT,
                    List.of(failureKey(account)),
                    Long.toString(ACCOUNT_LOCK_WINDOW.toMillis())
            );
            CounterSnapshot failures = parseSnapshot(raw, ACCOUNT_LOCK_WINDOW);
            if (failures != null && failures.count() >= ACCOUNT_FAILURE_LIMIT) {
                throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS.value(), ACCOUNT_LOCKED_MESSAGE,
                        failures.retryAfter());
            }
            return failures != null ? failures.count() : 0L;
        } catch (DataAccessException e) {
            throw protectionUnavailable();
        } catch (NumberFormatException e) {
            // 计数键被外部污染时无法判断锁定状态,认证保护必须 fail-closed。
            throw protectionUnavailable();
        }
    }

    /**
     * 登录失败后计数（每次失败刷新 TTL）：第 {@value ACCOUNT_FAILURE_LIMIT} 次失败起锁定
     * {@link #ACCOUNT_LOCK_WINDOW}——期间 checkAccountNotLocked 直接拒绝，无法再产生新失败，
     * 计数在第 10 次失败后 15 分钟整自然过期，锁定期确定。
     *
     * <p>同时在 IP 维度跟踪该账号名：SET 记「不同失败账号名」，不是「失败次数」。
     */
    public void recordLoginFailure(String account, String clientIp) {
        try {
            incrementWithTtl(failureKey(account), ACCOUNT_LOCK_WINDOW, true);
            redisTemplate.execute(
                    TRACK_IP_ACCOUNT_SCRIPT,
                    List.of(ipAccountsKey(clientIp)),
                    Long.toString(IP_FAILURE_WINDOW.toMillis()),
                    sha256(canonicalizeAccount(account)),
                    Integer.toString(IP_CHALLENGE_THRESHOLD)
            );
        } catch (DataAccessException e) {
            // 失败计数写不进去时不能继续把凭据错误当成已记录；阻断本次认证流程。
            throw protectionUnavailable();
        }
    }

    /** 登录成功清零失败计数：真人输错密码不该被之前的失败累计误锁。 */
    public void recordLoginSuccess(String account) {
        try {
            redisTemplate.delete(failureKey(account));
        } catch (DataAccessException ignored) {
            // 同上：读路径已 fail-closed，这里无需再抛
        }
    }

    private String failureKey(String account) {
        return "rate-limit:login-fail:" + sha256(canonicalizeAccount(account));
    }

    private String canonicalizeAccount(String account) {
        return account.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * IP 维度跨 purpose 共用一个键：注册验证码和重置验证码都是发短信，
     * 分开计数等于把单 IP 的短信额度翻倍，而攻击者两个都能用。
     */
    public void checkSendCode(String phone, String clientIp, String purpose) {
        check("send-code:" + purpose, phone + ":" + clientIp, CODE_LIMIT, "验证码发送过于频繁，请稍后再试");
        check("send-code:ip", clientIp, SEND_CODE_IP_LIMIT, "当前网络验证码请求过于频繁，请稍后再试");
        // 注册、找回和绑定共用号码额度，切换用途或来源 IP 不能刷新同号冷却。
        check("send-code:phone", phone, 1, "请稍后再申请验证码");
        check("send-code:phone-day", phone, CODE_PHONE_DAILY_LIMIT, CODE_PHONE_DAILY_WINDOW,
                "该手机号验证码申请已达24小时上限，请稍后再试");
    }

    public void checkGuestToken(String clientIp) {
        check("guest:ip", clientIp, GUEST_TOKEN_LIMIT, "游客令牌申请过于频繁，请稍后再试");
    }

    public void checkRegister(String phone, String clientIp) {
        check("register:ip", clientIp, REGISTER_IP_LIMIT, "注册请求过于频繁，请稍后再试");
        check("register:phone", phone, REGISTER_PHONE_LIMIT, "该手机号注册尝试过于频繁，请稍后再试");
    }

    public void checkResetPassword(String phone, String clientIp) {
        check("reset-password:ip", clientIp, RESET_PASSWORD_IP_LIMIT, "密码重置请求过于频繁，请稍后再试");
        check("reset-password:phone", phone, RESET_PASSWORD_PHONE_LIMIT,
                "该手机号密码重置尝试过于频繁，请稍后再试");
    }

    /**
     * Refresh 与登录/注册共用网关总量预算，但服务侧仍需独立限制，
     * 避免单个泄露凭据持续触发数据库查询和 JWT 签发。
     */
    public void checkRefresh(String refreshToken, String clientIp) {
        check("refresh:ip", clientIp, REFRESH_IP_LIMIT, "刷新请求过于频繁，请稍后再试");
        check("refresh:token", sha256(refreshToken), REFRESH_TOKEN_LIMIT,
                "该刷新凭据使用过于频繁，请稍后再试");
    }

    /** 登出接口同样是写操作，限制恶意重复撤销和审计写入洪水。 */
    public void checkLogout(Long userId, String refreshToken, String clientIp) {
        check("logout:ip", clientIp, LOGOUT_IP_LIMIT, "登出请求过于频繁，请稍后再试");
        if (userId != null) {
            check("logout:user", String.valueOf(userId), LOGOUT_USER_LIMIT,
                    "登出请求过于频繁，请稍后再试");
        }
        if (refreshToken != null && !refreshToken.isBlank()) {
            check("logout:token", sha256(refreshToken), LOGOUT_USER_LIMIT,
                    "登出请求过于频繁，请稍后再试");
        }
    }

    /**
     * 会话/登录历史查询也会触发 Redis 扫描或数据库查询，但不应消耗登出写操作额度。
     * 使用独立 bucket，避免一个客户端反复刷新设备列表把真正的 logout 请求一起限掉。
     */
    public void checkSessionRead(Long userId, String clientIp) {
        check("session-read:ip", clientIp, SESSION_READ_IP_LIMIT, "会话查询过于频繁，请稍后再试");
        if (userId != null) {
            check("session-read:user", String.valueOf(userId), SESSION_READ_USER_LIMIT,
                    "会话查询过于频繁，请稍后再试");
        }
    }

    /**
     * 判断是否需要图形验证码：账号失败 ≥3 或 IP 的不同失败账号数 ≥20。
     * 两个维度都读「本次请求之前」的状态——本次失败尚未写入。
     */
    public boolean requiresImageCaptcha(long accountFailures, String clientIp) {
        if (accountFailures >= ACCOUNT_CHALLENGE_THRESHOLD) {
            return true;
        }
        return distinctFailedAccountsFromIp(clientIp) >= IP_CHALLENGE_THRESHOLD;
    }

    /** 出图接口的 IP 限流。必须 > LOGIN_IP_LIMIT，见常量注释。 */
    public void checkCaptchaImage(String clientIp) {
        check("captcha-image:ip", clientIp, CAPTCHA_IMAGE_IP_LIMIT, "验证码请求过于频繁，请稍后再试");
    }

    private long distinctFailedAccountsFromIp(String clientIp) {
        try {
            String raw = redisTemplate.execute(
                    READ_IP_ACCOUNT_COUNT_SCRIPT,
                    List.of(ipAccountsKey(clientIp)),
                    Long.toString(IP_FAILURE_WINDOW.toMillis())
            );
            CounterSnapshot snap = parseSnapshot(raw, IP_FAILURE_WINDOW);
            return snap != null ? snap.count() : 0L;
        } catch (DataAccessException e) {
            throw protectionUnavailable();
        } catch (NumberFormatException e) {
            throw protectionUnavailable();
        }
    }

    private String ipAccountsKey(String clientIp) {
        return "rate-limit:ip-accounts:" + sha256(clientIp);
    }

    private void check(String scope, String rawKey, int limit, String limitMessage) {
        check(scope, rawKey, limit, WINDOW, limitMessage);
    }

    private void check(String scope, String rawKey, int limit, Duration window, String limitMessage) {
        String key = "rate-limit:" + scope + ":" + sha256(rawKey);
        CounterSnapshot attempts;
        try {
            attempts = incrementWithTtl(key, window, false);
        } catch (DataAccessException e) {
            throw protectionUnavailable();
        }
        if (attempts == null) {
            throw protectionUnavailable();
        }
        if (attempts.count() > limit) {
            throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS.value(), limitMessage,
                    attempts.retryAfter());
        }
    }

    private CounterSnapshot incrementWithTtl(String key, Duration ttl, boolean refreshTtl) {
        String raw = redisTemplate.execute(
                INCREMENT_WITH_TTL_SCRIPT,
                List.of(key),
                Long.toString(ttl.toMillis()),
                refreshTtl ? "1" : "0"
        );
        return parseSnapshot(raw, ttl);
    }

    private CounterSnapshot parseSnapshot(String raw, Duration fallbackWindow) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String[] parts = raw.split("\\|", -1);
        if (parts.length != 2) {
            throw protectionUnavailable();
        }
        try {
            long count = Long.parseLong(parts[0]);
            long ttlMillis = Long.parseLong(parts[1]);
            if (count < 0) {
                throw protectionUnavailable();
            }
            if (ttlMillis < 0) {
                ttlMillis = fallbackWindow.toMillis();
            }
            long retryAfterSeconds = Math.max(1L, (ttlMillis + 999L) / 1000L);
            return new CounterSnapshot(count, Long.toString(retryAfterSeconds));
        } catch (NumberFormatException e) {
            throw protectionUnavailable();
        }
    }

    private record CounterSnapshot(long count, String retryAfter) {
    }

    private BusinessException protectionUnavailable() {
        return new BusinessException(HttpStatus.SERVICE_UNAVAILABLE.value(), PROTECTION_UNAVAILABLE_MESSAGE);
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
}
