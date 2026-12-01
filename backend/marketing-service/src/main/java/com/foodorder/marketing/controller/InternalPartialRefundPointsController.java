package com.foodorder.marketing.controller;

import com.foodorder.common.result.Result;
import com.foodorder.marketing.dto.PointOrderRewardV2DTO;
import com.foodorder.marketing.dto.PointRefundV2DTO;
import com.foodorder.marketing.service.impl.PartialRefundPointsService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/marketing/points/v2")
public class InternalPartialRefundPointsController {
    private final PartialRefundPointsService points;

    public InternalPartialRefundPointsController(PartialRefundPointsService points) {
        this.points = points;
    }

    @PostMapping("/order-reward")
    public Result<String> award(@Valid @RequestBody PointOrderRewardV2DTO command) {
        points.award(command);
        return Result.successMessage("商品净额积分已发放");
    }

    @PostMapping("/refund-deduct")
    public Result<String> reverse(@Valid @RequestBody PointRefundV2DTO command) {
        points.reverse(command);
        return Result.successMessage("单笔售后积分已处理");
    }
}
