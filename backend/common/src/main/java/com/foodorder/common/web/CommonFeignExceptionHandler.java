package com.foodorder.common.web;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.result.Result;
import com.foodorder.common.result.OutcomeStatus;
import feign.FeignException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@Slf4j
public class CommonFeignExceptionHandler {
    private static final String BUSINESS_REJECTION_MESSAGE = "下游业务请求被拒绝";
    private static final String RATE_LIMIT_MESSAGE = "下游请求过于频繁，请稍后重试";
    private static final String DOWNSTREAM_UNAVAILABLE_MESSAGE = "下游服务暂时不可用，请稍后重试";
    private static final String DEFAULT_RETRY_AFTER_SECONDS = "1";

    private final ObjectMapper objectMapper;

    public CommonFeignExceptionHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @ExceptionHandler(FeignException.class)
    public ResponseEntity<Result<String>> handleFeignException(FeignException exception) {
        int status = exception.status();
        if (isBusinessRejection(status) || status == HttpStatus.TOO_MANY_REQUESTS.value()) {
            String fallbackMessage = status == HttpStatus.TOO_MANY_REQUESTS.value()
                    ? RATE_LIMIT_MESSAGE
                    : BUSINESS_REJECTION_MESSAGE;
            DownstreamError error = decode(exception, status, fallbackMessage);
            log.debug("下游业务拒绝: status={}, code={}, message={}", status, error.code(), error.message());
            ResponseEntity.BodyBuilder response = ResponseEntity.status(status);
            if (status == HttpStatus.TOO_MANY_REQUESTS.value()) {
                response.header(HttpHeaders.RETRY_AFTER, retryAfter(exception));
            }
            int responseCode = status == HttpStatus.TOO_MANY_REQUESTS.value() ? status : error.code();
            return response.body(Result.fail(responseCode, error.message(), error.outcome()));
        }

        log.warn("下游服务调用失败: status={}, type={}", status, exception.getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(Result.fail(HttpStatus.SERVICE_UNAVAILABLE.value(), DOWNSTREAM_UNAVAILABLE_MESSAGE,
                        OutcomeStatus.UNKNOWN));
    }

    private boolean isBusinessRejection(int status) {
        return status >= 400 && status < 500 && status != 408 && status != 429;
    }

    private String retryAfter(FeignException exception) {
        return exception.responseHeaders().entrySet().stream()
                .filter(entry -> HttpHeaders.RETRY_AFTER.equalsIgnoreCase(entry.getKey()))
                .flatMap(entry -> entry.getValue().stream())
                .filter(value -> value != null && !value.isBlank())
                .findFirst()
                .orElse(DEFAULT_RETRY_AFTER_SECONDS);
    }

    private DownstreamError decode(FeignException exception, int fallbackCode, String fallbackMessage) {
        try {
            JsonNode body = objectMapper.readTree(exception.contentUTF8());
            if (body == null) {
                return new DownstreamError(fallbackCode, fallbackMessage, null);
            }
            int code = body.path("code").asInt(fallbackCode);
            String message = body.path("message").asText();
            return new DownstreamError(
                    code >= 400 && code < 600 ? code : fallbackCode,
                    message == null || message.isBlank() ? fallbackMessage : message,
                    parseOutcome(body.get("outcome"))
            );
        } catch (JsonProcessingException ignored) {
            return new DownstreamError(fallbackCode, fallbackMessage, null);
        }
    }

    private OutcomeStatus parseOutcome(JsonNode node) {
        if (node == null || !node.isTextual() || node.asText().isBlank()) {
            return null;
        }
        try {
            return OutcomeStatus.valueOf(node.asText().trim());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private record DownstreamError(int code, String message, OutcomeStatus outcome) {
    }
}
