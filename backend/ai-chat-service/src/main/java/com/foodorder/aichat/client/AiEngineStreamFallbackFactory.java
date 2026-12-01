package com.foodorder.aichat.client;

import com.alibaba.csp.sentinel.slots.block.flow.FlowException;
import com.foodorder.common.exception.BusinessException;
import org.springframework.cloud.openfeign.FallbackFactory;

public final class AiEngineStreamFallbackFactory implements FallbackFactory<AiEngineStreamClient> {
    @Override public AiEngineStreamClient create(Throwable cause) {
        return (request, options) -> {
            if (cause instanceof FlowException) { throw new BusinessException(429, "实验助手繁忙，请稍后重试"); }
            if (cause instanceof BusinessException business) { throw business; }
            throw new BusinessException(503, "实验流式助手暂不可用，请稍后重试");
        };
    }
}
