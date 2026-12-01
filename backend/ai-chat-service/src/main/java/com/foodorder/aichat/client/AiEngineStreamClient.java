package com.foodorder.aichat.client;

import com.foodorder.aichat.client.dto.AiEngineStepRequest;
import com.foodorder.aichat.client.dto.AiEngineStepResponse;
import feign.Request;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@Profile("python-ai-engine")
@FeignClient(name="ai-engine-service", contextId="pythonAiEngineStreamClient", url="${ai.engine.pilot.url:}",
        configuration=AiEngineFeignConfiguration.class, fallbackFactory=AiEngineStreamFallbackFactory.class)
public interface AiEngineStreamClient {
    @PostMapping("/internal/ai-engine/v1/steps/stream")
    AiEngineStepResponse stream(@RequestBody AiEngineStepRequest request, Request.Options options);
}
