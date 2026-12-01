package com.foodorder.seckill.vo;

public record SeckillDlqReplayResultVO(
        String batchId,
        int requestedCount,
        int replayedCount,
        int failedCount) {
}
