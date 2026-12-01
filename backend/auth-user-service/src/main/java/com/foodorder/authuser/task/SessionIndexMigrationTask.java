package com.foodorder.authuser.task;

import com.foodorder.authuser.service.impl.SessionIndexService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class SessionIndexMigrationTask {
    private final SessionIndexService sessionIndexService;

    public SessionIndexMigrationTask(SessionIndexService sessionIndexService) {
        this.sessionIndexService = sessionIndexService;
    }

    // Redis 脚本原子推进共享游标，多实例不会重复领取同一批，也不需要额外调度锁。
    @Scheduled(fixedDelayString = "${foodorder.auth.session-index-migration-delay-ms:1000}")
    public void migrateLegacySessions() {
        try {
            sessionIndexService.migrateNextBatch();
        } catch (RuntimeException exception) {
            log.warn("补建会话索引失败，下次继续", exception);
        }
    }
}
