package com.foodorder.seckill.controller;

import com.foodorder.common.result.Result;
import com.foodorder.seckill.dto.SeckillOrderReleaseDTO;
import com.foodorder.seckill.service.SeckillOrderReleaseService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/seckill/orders")
public class InternalSeckillOrderController {
    private final SeckillOrderReleaseService releaseService;

    public InternalSeckillOrderController(SeckillOrderReleaseService releaseService) {
        this.releaseService = releaseService;
    }

    @PostMapping("/{seckillNo}/release")
    public Result<String> release(
            @PathVariable("seckillNo") String seckillNo,
            @Valid @RequestBody SeckillOrderReleaseDTO request) {
        releaseService.requestRelease(seckillNo, request);
        return Result.success(request.releaseNo());
    }
}
