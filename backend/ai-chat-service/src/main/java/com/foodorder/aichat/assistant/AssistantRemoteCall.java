package com.foodorder.aichat.assistant;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.common.result.OutcomeStatus;
import feign.FeignException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

import java.util.function.Supplier;

public final class AssistantRemoteCall {
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private AssistantRemoteCall() {
    }

    public static <T> T requireData(Supplier<Result<T>> request, String fallbackMessage) {
        T data = dataOrNull(request, fallbackMessage);
        if (data == null) {
            // 与 code != 200 分开抛：code == 200 时 result.getMessage() 是成功文案
            // （Result.success 写死 "success"），复用它会让用户看到 503 配 "success"。
            throw new BusinessException(503, fallbackMessage);
        }
        return data;
    }

    /**
     * 与 {@link #requireData} 共用 FeignException 解码和业务码检查，但把「data 为 null」
     * 的判定留给调用方。
     *
     * <p>读类工具需要这个区分：列表查询拿到 null 应当降级成空列表（「你还没有优惠券」是正确答案，
     * 不是故障），详情查询拿到 null 要抛自己的 404（「菜品不存在或已下架」比「下游不可用」准确）。
     * 统一按 503 处理会把这两种正常业务结论都报成故障。
     */
    public static <T> T dataOrNull(Supplier<Result<T>> request, String fallbackMessage) {
        Result<T> result;
        try {
            result = request.get();
        } catch (FeignException ex) {
            throw decode(ex, fallbackMessage);
        }
        if (result == null) {
            throw new BusinessException(503, fallbackMessage);
        }
        if (result.getCode() != 200 || result.getOutcome() != null && result.getOutcome() != OutcomeStatus.SUCCESS) {
            throw new BusinessException(
                    normalizedCode(result.getCode()),
                    hasText(result.getMessage()) ? result.getMessage() : fallbackMessage,
                    result.getOutcome()
            );
        }
        return result.getData();
    }

    private static BusinessException decode(FeignException exception, String fallbackMessage) {
        int status = exception.status();
        int code = status >= 400 && status < 600 ? status : 503;
        String message = fallbackMessage;
        OutcomeStatus outcome = null;
        try {
            JsonNode body = OBJECT_MAPPER.readTree(exception.contentUTF8());
            if (body != null && body.hasNonNull("outcome")) {
                try { outcome = OutcomeStatus.valueOf(body.path("outcome").asText()); }
                catch (IllegalArgumentException ignored) { /* 未知新枚举保留 HTTP 错误语义。 */ }
            }
            if (body != null) {
                int bodyCode = body.path("code").asInt(code);
                code = normalizedCode(bodyCode);
                String bodyMessage = body.path("message").asText();
                if (hasText(bodyMessage)) {
                    message = bodyMessage;
                }
            }
        } catch (JsonProcessingException ignored) {
            // Fall back to the HTTP status and endpoint-specific safe message.
        }
        if (status == HttpStatus.TOO_MANY_REQUESTS.value()) {
            return new BusinessException(status, message, retryAfter(exception), outcome);
        }
        return new BusinessException(code, message, outcome);
    }

    private static String retryAfter(FeignException exception) {
        return exception.responseHeaders().entrySet().stream()
                .filter(entry -> HttpHeaders.RETRY_AFTER.equalsIgnoreCase(entry.getKey()))
                .flatMap(entry -> entry.getValue().stream())
                .filter(AssistantRemoteCall::hasText)
                .findFirst()
                .orElse("1");
    }

    private static int normalizedCode(int code) {
        return code >= 400 && code < 600 ? code : 503;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
