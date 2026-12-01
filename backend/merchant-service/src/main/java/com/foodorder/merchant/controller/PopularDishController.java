package com.foodorder.merchant.controller;

import com.foodorder.common.result.Result;
import com.foodorder.merchant.service.PopularDishService;
import com.foodorder.merchant.vo.PopularDishRankingVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/user/merchant/popular-dishes")
public class PopularDishController {
    private final PopularDishService service;

    public PopularDishController(PopularDishService service) {
        this.service = service;
    }

    @GetMapping
    public Result<PopularDishRankingVO> get() {
        return Result.success(service.getRanking());
    }
}
