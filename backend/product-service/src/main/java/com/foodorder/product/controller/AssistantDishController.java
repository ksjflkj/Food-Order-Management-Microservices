package com.foodorder.product.controller;

import com.foodorder.common.result.Result;
import com.foodorder.product.service.UserDishBrowseService;
import com.foodorder.product.vo.UserDishListVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/internal/product/assistant")
public class AssistantDishController {
    private final UserDishBrowseService userDishBrowseService;

    public AssistantDishController(UserDishBrowseService userDishBrowseService) {
        this.userDishBrowseService = userDishBrowseService;
    }

    @GetMapping("/dishes")
    public Result<List<UserDishListVO>> search(
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "merchantId", required = false) Long merchantId,
            @RequestParam(value = "categoryId", required = false) Long categoryId,
            @RequestParam(value = "limit", required = false) Integer limit
    ) {
        return Result.success(userDishBrowseService.searchDishes(keyword, merchantId, categoryId, limit));
    }

    @GetMapping("/dishes/{dishId}")
    public Result<UserDishListVO> detail(@PathVariable Long dishId) {
        return Result.success(userDishBrowseService.getDishDetail(dishId));
    }
}
