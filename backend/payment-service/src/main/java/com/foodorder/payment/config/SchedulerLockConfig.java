package com.foodorder.payment.config;

import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * 补偿类定时任务的分布式锁。
 *
 * <p>仓库里多数定时任务靠按行条件 UPDATE（CAS）领取记录，因此即使多个实例同时扫描，
 * 同一条业务记录也只有一个实例能取得执行权。{@code OrderEventDispatcher.claimEvent}、
 * {@code claimReversalTask}、秒杀的 {@code claimMaterialization} 都是这个形状；CAS 仍是
 * 正确性边界，不能用 ShedLock 替代。
 *
 * <p>ShedLock 的作用是限制整轮扫描只由一个实例进入，抑制重复 SELECT、CAS 竞争、远程调用压力
 * 和日志噪音。部分任务还存在 CAS 领取前的远程调用，锁也覆盖该窗口；冲正任务则先 CAS claim
 * 再远程调用，加锁只是降低多实例重复扫描，不是资金一致性的必要条件。
 *
 * <p>{@code usingDbTime()}：锁的到期判断走 MySQL 服务端时钟，而不是各应用节点的墙上时钟。
 * 否则时钟快的节点会认为锁已过期而提前抢锁，锁本身就失去意义——与 P2-3 里秒杀结束栅栏
 * 改读 {@code redis.call('TIME')} 是同一个道理：多实例判定的时间基准必须只有一个。
 */
@Configuration
@EnableSchedulerLock(defaultLockAtMostFor = "PT30S")
public class SchedulerLockConfig {

    @Bean
    public LockProvider lockProvider(JdbcTemplate jdbcTemplate, PlatformTransactionManager transactionManager) {
        return new JdbcTemplateLockProvider(lockProviderConfiguration(jdbcTemplate, transactionManager));
    }

    /**
     * 单独抽出来是为了可测：{@link JdbcTemplateLockProvider} 不暴露自己的 Configuration，
     * 只能反射进库的私有字段才能验证 usingDbTime 是否真的开着——那种断言会随库版本失效。
     */
    static JdbcTemplateLockProvider.Configuration lockProviderConfiguration(
            JdbcTemplate jdbcTemplate, PlatformTransactionManager transactionManager) {
        return JdbcTemplateLockProvider.Configuration.builder()
                .withJdbcTemplate(jdbcTemplate)
                // 传入事务管理器，让 ShedLock 用独立事务写锁表：
                // 否则锁的获取/释放会挂在调用方事务上，业务回滚会把释放锁一起回滚掉。
                .withTransactionManager(transactionManager)
                .usingDbTime()
                .build();
    }
}
