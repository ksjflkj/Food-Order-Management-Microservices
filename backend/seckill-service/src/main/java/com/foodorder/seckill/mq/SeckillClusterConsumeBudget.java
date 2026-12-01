package com.foodorder.seckill.mq;

public interface SeckillClusterConsumeBudget {
    Decision acquire();

    static SeckillClusterConsumeBudget disabled() {
        return () -> Decision.DISABLED;
    }

    enum Decision {
        DISABLED,
        ALLOWED,
        REJECTED,
        UNAVAILABLE
    }
}
