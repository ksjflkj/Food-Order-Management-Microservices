package com.foodorder.aichat.assistant.tool.read;

import com.foodorder.aichat.assistant.AssistantRemoteCall;
import com.foodorder.common.result.Result;

import java.util.function.Supplier;

final class ReadToolSupport {
    private ReadToolSupport() {
    }

    // 必须走 AssistantRemoteCall：原先直接收 Result 的版本不接 FeignException。下游业务异常经
    // CommonGlobalExceptionHandler 会带真实 4xx/5xx 状态返回（HttpStatus.resolve 解不出的业务码
    // 降到 400），Feign 默认解码器对非 2xx 先抛 FeignException，Result 压根没被解出来——旧版本的
    // code 判断根本没机会执行，异常一路穿到 ToolExecutor 的 RuntimeException 兜底，语义退化成
    // TOOL_UNAVAILABLE「查询暂时失败」。
    static <T> T dataOrNull(Supplier<Result<T>> request) {
        return AssistantRemoteCall.dataOrNull(request, "下游查询暂时不可用");
    }
}
