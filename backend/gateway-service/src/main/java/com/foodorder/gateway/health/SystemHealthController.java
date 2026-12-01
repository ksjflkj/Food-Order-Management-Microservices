package com.foodorder.gateway.health;

import com.foodorder.common.result.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/public/system")
public class SystemHealthController {
    private final SystemHealthService systemHealthService;

    public SystemHealthController(SystemHealthService systemHealthService) {
        this.systemHealthService = systemHealthService;
    }

    @GetMapping("/health")
    public Mono<Result<SystemHealthService.PublicSystemHealthSummary>> health() {
        return systemHealthService.getHealth()
                .map(SystemHealthService.SystemHealthSummary::toPublicView)
                .map(Result::success);
    }
}
