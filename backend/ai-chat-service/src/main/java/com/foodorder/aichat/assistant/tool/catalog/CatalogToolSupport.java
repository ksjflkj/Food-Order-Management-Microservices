package com.foodorder.aichat.assistant.tool.catalog;

import com.foodorder.aichat.assistant.AssistantRemoteCall;
import com.foodorder.common.result.Result;

import java.util.function.Supplier;

final class CatalogToolSupport {
    private CatalogToolSupport() {
    }

    // 统一走 AssistantRemoteCall：旧实现不接 FeignException，下游抛 BusinessException 时
    // 被全局 handler 映射成真实 4xx/5xx，Feign 直接抛异常而不解码 Result，语义在这里全部丢失。
    static <T> T dataOrNull(Supplier<Result<T>> request) {
        return AssistantRemoteCall.dataOrNull(request, "下游查询暂时不可用");
    }
}
