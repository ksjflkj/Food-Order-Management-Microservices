package com.foodorder.common.web;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@Slf4j
public class CommonGlobalExceptionHandler {
    private static final String DEFAULT_RETRY_AFTER_SECONDS = "1";

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<Result<String>> handleBusinessException(BusinessException e) {
        HttpStatus status = HttpStatus.resolve(e.getCode());
        if (status == null || (!status.is4xxClientError() && !status.is5xxServerError())) {
            status = HttpStatus.BAD_REQUEST;
        }
        // 4xx 业务异常（余额不足、参数冲突等）是正常业务流，落日志只会刷屏，给 debug 即可；
        // 映射到 5xx 的业务异常（如「支付请求与订单不一致」）往往意味着上游状态错乱，必须留痕。
        if (status.is5xxServerError()) {
            log.warn("业务异常映射到5xx: code={}, message={}", e.getCode(), e.getMessage());
        } else {
            log.debug("业务异常: code={}, message={}", e.getCode(), e.getMessage());
        }
        ResponseEntity.BodyBuilder response = ResponseEntity.status(status)
                .contentType(MediaType.APPLICATION_JSON);
        if (status == HttpStatus.TOO_MANY_REQUESTS) {
            String retryAfter = e.getRetryAfter();
            response.header(HttpHeaders.RETRY_AFTER,
                    retryAfter == null || retryAfter.isBlank() ? DEFAULT_RETRY_AFTER_SECONDS : retryAfter);
        }
        return response.body(Result.fail(e.getCode(), e.getMessage(), e.getOutcome()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result<String>> handleValidationException(MethodArgumentNotValidException e) {
        return handleBindingException(e);
    }

    @ExceptionHandler(BindException.class)
    public ResponseEntity<Result<String>> handleBindingException(BindException e) {
        var error = e.getBindingResult().getFieldError();
        // 类型绑定失败的默认文案包含 Java 类型和原始输入，只返回固定的外部提示。
        String message = error == null ? "参数校验失败"
                : error.isBindingFailure() ? "请求参数格式或类型不正确" : error.getDefaultMessage();
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Result.fail(message));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Result<String>> handleArgumentTypeMismatch(MethodArgumentTypeMismatchException e) {
        return ResponseEntity.badRequest().contentType(MediaType.APPLICATION_JSON)
                .body(Result.fail("请求参数格式或类型不正确"));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Result<String>> handleUnsupportedMethod(HttpRequestMethodNotSupportedException e) {
        ResponseEntity.BodyBuilder response = ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .contentType(MediaType.APPLICATION_JSON);
        if (e.getSupportedHttpMethods() != null) {
            response.allow(e.getSupportedHttpMethods().toArray(org.springframework.http.HttpMethod[]::new));
        }
        return response.body(Result.fail(405, "请求方法不支持"));
    }

    @ExceptionHandler({NoHandlerFoundException.class, NoResourceFoundException.class})
    public ResponseEntity<Result<String>> handleNotFound(Exception e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON)
                .body(Result.fail(404, "请求资源不存在"));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Result<String>> handleUnreadableMessage(HttpMessageNotReadableException e) {
        // 请求体尚未完成反序列化，不应把非法字段类型当成服务故障，也不能回显私有凭证内容。
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Result.fail("请求体格式或字段类型不正确"));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Result<String>> handleConstraintViolationException(ConstraintViolationException e) {
        // 与 MethodArgumentNotValidException 对齐：返回具体违规信息而不是笼统的「参数校验失败」，
        // 否则调用方拿着 400 却不知道哪个参数错；此前还把 e 的细节整个丢弃了。
        String message = e.getConstraintViolations().stream()
                .findFirst()
                .map(violation -> violation.getMessage())
                .orElse("参数校验失败");
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Result.fail(message));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<String>> handleException(Exception e) {
        // 此处若不落日志，所有未预期异常（NPE、DB 超时等）在线上零痕迹——返回给前端的
        // 是固定文案，排障无从下手。堆栈只进服务端日志，不会外泄给客户端。
        log.error("未处理异常", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Result.error("系统繁忙，请稍后重试"));
    }
}
