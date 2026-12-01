package com.foodorder.marketing.task;

import com.foodorder.marketing.service.impl.PartialRefundPointsService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class PointCreditRecoveryTask {
    private static final int BATCH_SIZE = 100;
    private final PartialRefundPointsService points;

    public PointCreditRecoveryTask(PartialRefundPointsService points) {
        this.points = points;
    }

    @Scheduled(fixedDelay = 60_000)
    public void recover() {
        points.recoverCredits(BATCH_SIZE);
    }
}
