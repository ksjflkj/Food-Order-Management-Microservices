package com.foodorder.seckill.service;

public enum ReleaseOutcome {
    NOT_ELIGIBLE,
    WAITING_FOR_TERMINAL_RESULTS,
    RETRYABLE_STATE_MISSING,
    RELEASED,
    ALREADY_RELEASED
}
