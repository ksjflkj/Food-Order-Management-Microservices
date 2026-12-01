package com.foodorder.order.controller;

import com.foodorder.common.result.Result;
import com.foodorder.order.service.PopularDishSalesService;
import com.foodorder.order.vo.PopularDishSalesVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/order/popular-dishes")
public class InternalPopularDishController {
    private final PopularDishSalesService service;

    public InternalPopularDishController(PopularDishSalesService service) {
        this.service = service;
    }

    @GetMapping
    public Result<PopularDishSalesVO> get() {
        return Result.success(service.getLastSevenDays());
    }
}
