package com.foodorder.order.config;

import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Locks the lifecycle scans so multiple order-service instances do not all load the same page
 * of overdue orders before their per-row CAS checks run.
 */
@Configuration
@EnableSchedulerLock(defaultLockAtMostFor = "PT30S")
@ConditionalOnProperty(
        prefix = "foodorder.order.scheduling",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class OrderSchedulerLockConfig {

    @Bean
    public LockProvider orderLockProvider(
            JdbcTemplate jdbcTemplate,
            PlatformTransactionManager transactionManager
    ) {
        return new JdbcTemplateLockProvider(lockProviderConfiguration(jdbcTemplate, transactionManager));
    }

    static JdbcTemplateLockProvider.Configuration lockProviderConfiguration(
            JdbcTemplate jdbcTemplate,
            PlatformTransactionManager transactionManager
    ) {
        return JdbcTemplateLockProvider.Configuration.builder()
                .withJdbcTemplate(jdbcTemplate)
                .withTransactionManager(transactionManager)
                .usingDbTime()
                .build();
    }
}
