package com.foodorder.common.result;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class Result<T> {
    private int code;
    private String message;
    private T data;
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private OutcomeStatus outcome;

    public Result() {
    }

    private Result(int code, String message, T data) {
        this.code = code;
        this.message = message;
        this.data = data;
    }

    public static <T> Result<T> success(T data) {
        return new Result<>(200, "success", data);
    }

    public static Result<String> successMessage(String message) {
        return new Result<>(200, message, null);
    }

    public static <T> Result<T> fail(String message) {
        return new Result<>(400, message, null);
    }

    public static <T> Result<T> fail(int code, String message) {
        return new Result<>(code, message, null);
    }

    public static <T> Result<T> error(String message) {
        return new Result<>(500, message, null);
    }

    public static <T> Result<T> fail(int code, String message, OutcomeStatus outcome) {
        Result<T> result = fail(code, message);
        result.setOutcome(outcome);
        return result;
    }

    public Result<T> withOutcome(OutcomeStatus outcome) {
        this.outcome = outcome;
        return this;
    }

}
