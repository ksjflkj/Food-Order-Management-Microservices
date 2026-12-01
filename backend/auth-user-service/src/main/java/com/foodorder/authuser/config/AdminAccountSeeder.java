package com.foodorder.authuser.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.foodorder.authuser.entity.User;
import com.foodorder.authuser.mapper.UserMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 取代 init-sql 里写死口令的种子管理员（原 admin/admin123 的 BCrypt 哈希已随 Git 历史公开，
 * 等于把 ADMIN 凭证公开发布，见 docs/2026-08-16-全面代码审查报告.md H-1）。
 *
 * <p>仅在显式配置 {@code foodorder.admin-seed.username/password}（默认映射
 * {@code ADMIN_SEED_USERNAME} / {@code ADMIN_SEED_PASSWORD} 环境变量）时创建：
 * <ul>
 *   <li>两者均未配置——静默跳过（生产环境默认，不产生任何管理员）；</li>
 *   <li>只配了一半——告警跳过，避免误建「用户名对、口令空」的半成品；</li>
 *   <li>口令短于 8 位——告警跳过，不把弱口令种进库（与注册策略收紧方向一致）；</li>
 *   <li>用户名已存在（含历史 SQL 种子行）——跳过且【绝不覆盖】，防止改配置误重置现有管理员口令。</li>
 * </ul>
 * 口令只经环境变量进入进程内存做 BCrypt，不落日志、不落 Git。
 */
@Component
@Slf4j
public class AdminAccountSeeder implements ApplicationRunner {
    private static final int MIN_PASSWORD_LENGTH = 8;

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final String seedUsername;
    private final String seedPassword;

    public AdminAccountSeeder(
            UserMapper userMapper,
            PasswordEncoder passwordEncoder,
            @Value("${foodorder.admin-seed.username:}") String seedUsername,
            @Value("${foodorder.admin-seed.password:}") String seedPassword
    ) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
        this.seedUsername = seedUsername;
        this.seedPassword = seedPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        boolean hasUsername = StringUtils.hasText(seedUsername);
        boolean hasPassword = StringUtils.hasText(seedPassword);
        if (!hasUsername && !hasPassword) {
            return;
        }
        if (!hasUsername || !hasPassword) {
            log.warn("ADMIN_SEED_USERNAME 与 ADMIN_SEED_PASSWORD 必须同时设置，跳过管理员初始化");
            return;
        }
        if (seedPassword.length() < MIN_PASSWORD_LENGTH) {
            log.error("管理员种子口令短于 {} 位，拒绝创建弱口令管理员，跳过初始化", MIN_PASSWORD_LENGTH);
            return;
        }
        String username = seedUsername.trim();
        User existing = userMapper.selectOne(
                new LambdaQueryWrapper<User>().eq(User::getUsername, username)
        );
        if (existing != null) {
            log.info("管理员账号已存在，跳过种子初始化: username={}, role={}", username, existing.getRole());
            return;
        }
        User admin = new User();
        admin.setUsername(username);
        admin.setPassword(passwordEncoder.encode(seedPassword));
        admin.setNickname("超级管理员");
        admin.setRole("ADMIN");
        admin.setStatus(1);
        try {
            userMapper.insert(admin);
        } catch (DuplicateKeyException ex) {
            // 多实例并发启动时的 TOCTOU：uk_username 兜底，对手已建好即目的达成。
            log.info("管理员账号已被并发实例创建，跳过种子初始化: username={}", username);
            return;
        }
        log.info("已按环境变量创建种子管理员: username={}, userId={}（请首次登录后修改口令）", username, admin.getId());
    }
}
