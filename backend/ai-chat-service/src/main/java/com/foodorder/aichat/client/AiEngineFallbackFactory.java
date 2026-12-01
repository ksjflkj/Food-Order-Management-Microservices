package com.foodorder.aichat.client;

import com.alibaba.csp.sentinel.slots.block.flow.FlowException;
import com.foodorder.common.exception.BusinessException;
import org.springframework.cloud.openfeign.FallbackFactory;

/** Python 本地并发额度用尽仍是背压，不能把健康模型路径变成网关的 5xx 熔断样本。 */
public final class AiEngineFallbackFactory implements FallbackFactory<AiEngineClient> {
    @Override
    public AiEngineClient create(Throwable cause) {
        return (request, options) -> {
            if (cause instanceof FlowException) {
                throw new BusinessException(429, "实验助手繁忙，请稍后重试");
            }
            if (cause instanceof BusinessException business) { throw business; }
            throw new BusinessException(503, "实验助手暂不可用，请稍后重试");
        };
    }
}
