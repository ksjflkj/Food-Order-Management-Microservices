package com.foodorder.authuser;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@MapperScan("com.foodorder.authuser.mapper")
@EnableScheduling
// 登录由数据库用户和 JWT 链路处理，不能再创建并输出未使用的 Spring 默认账号口令。
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class AuthUserApplication {
    public static void main(String[] args) {
        SpringApplication.run(AuthUserApplication.class, args);
    }
}
