package com.foodorder.order.controller;

import com.foodorder.common.result.Result;
import com.foodorder.order.dto.SeckillOrderMaterializeDTO;
import com.foodorder.order.service.SeckillOrderMaterializationService;
import com.foodorder.order.vo.SeckillOrderMaterializationVO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/internal/order/seckill-materializations")
public class InternalSeckillOrderController {
    private final SeckillOrderMaterializationService materializationService;

    public InternalSeckillOrderController(SeckillOrderMaterializationService materializationService) {
        this.materializationService = materializationService;
    }

    @PostMapping
    public Result<SeckillOrderMaterializationVO> materialize(
            @Valid @RequestBody SeckillOrderMaterializeDTO dto
    ) {
        return Result.success(materializationService.materialize(dto));
    }

    @GetMapping("/{seckillNo}")
    public Result<SeckillOrderMaterializationVO> getBySeckillNo(
            @PathVariable @NotBlank @Size(max = 50) String seckillNo
    ) {
        return Result.success(materializationService.getBySeckillNo(seckillNo));
    }
}
