package com.foodorder.seckill.mq;

public interface SeckillDlqReplayBudget {
    enum Decision {
        ALLOWED,
        REJECTED,
        UNAVAILABLE
    }

    Decision tryAcquire(int permits);
}
