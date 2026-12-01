package com.foodorder.common.exception;

import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.common.result.Result;
import lombok.Getter;

@Getter
public class BusinessException extends RuntimeException {
    private final int code;
    private final String retryAfter;
    private final OutcomeStatus outcome;

    public BusinessException(String message) {
        this(400, message);
    }

    public BusinessException(int code, String message) {
        this(code, message, (String) null);
    }

    public BusinessException(int code, String message, String retryAfter) {
        this(code, message, retryAfter, null);
    }

    public BusinessException(int code, String message, OutcomeStatus outcome) {
        this(code, message, null, outcome);
    }

    public BusinessException(int code, String message, String retryAfter, OutcomeStatus outcome) {
        super(message);
        this.code = code;
        this.retryAfter = retryAfter;
        this.outcome = outcome;
    }

    public static BusinessException fromResult(Result<?> result, String fallbackMessage) {
        if (result == null) {
            return new BusinessException(503, fallbackMessage, OutcomeStatus.UNKNOWN);
        }
        int resultCode = result.getCode();
        OutcomeStatus outcome = result.getOutcome();
        if (outcome == OutcomeStatus.UNKNOWN && (resultCode < 400 || resultCode >= 600)) {
            return new BusinessException(503,
                    result.getMessage() == null || result.getMessage().isBlank()
                            ? fallbackMessage
                            : result.getMessage(),
                    OutcomeStatus.UNKNOWN);
        }
        int code = resultCode >= 400 && resultCode < 600 ? resultCode : 400;
        if (outcome == null) {
            outcome = code >= 500 || code == 408 || code == 429
                    ? OutcomeStatus.UNKNOWN
                    : OutcomeStatus.CONFIRMED_FAILURE;
        }
        String message = result.getMessage() == null || result.getMessage().isBlank()
                ? fallbackMessage
                : result.getMessage();
        return new BusinessException(code, message, outcome);
    }

}
