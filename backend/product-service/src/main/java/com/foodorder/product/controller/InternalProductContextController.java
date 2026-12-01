package com.foodorder.product.controller;

import com.foodorder.common.result.Result;
import com.foodorder.product.service.UserDishBrowseService;
import com.foodorder.product.vo.UserDishListVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/internal/product/context")
public class InternalProductContextController {
    private final UserDishBrowseService userDishBrowseService;

    public InternalProductContextController(UserDishBrowseService userDishBrowseService) {
        this.userDishBrowseService = userDishBrowseService;
    }

    @GetMapping("/merchants/{merchantId}/dishes")
    public Result<List<UserDishListVO>> merchantDishes(@PathVariable Long merchantId) {
        return Result.success(userDishBrowseService.listMerchantDishes(merchantId));
    }
}
