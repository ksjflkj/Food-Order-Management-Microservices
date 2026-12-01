package com.foodorder.seckill.mq;

public final class SeckillOrderMessageIdentity {
    private SeckillOrderMessageIdentity() {
    }

    public static boolean isValid(SeckillOrderMessage message) {
        if (message == null
                || message.getActivityId() == null || message.getActivityId() <= 0
                || message.getUserId() == null || message.getUserId() <= 0
                || !Integer.valueOf(1).equals(message.getQuantity())) {
            return false;
        }
        String seckillNo = message.getSeckillNo();
        if (seckillNo == null || seckillNo.length() > 50) {
            return false;
        }
        String prefix = "SK-" + message.getActivityId() + "-";
        return seckillNo.startsWith(prefix)
                && seckillNo.length() > prefix.length()
                && !seckillNo.substring(prefix.length()).isBlank();
    }
}
