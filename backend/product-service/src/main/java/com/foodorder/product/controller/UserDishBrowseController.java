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
@RequestMapping("/api/user/merchant")
public class UserDishBrowseController {
    private final UserDishBrowseService userDishBrowseService;

    public UserDishBrowseController(UserDishBrowseService userDishBrowseService) {
        this.userDishBrowseService = userDishBrowseService;
    }

    @GetMapping("/{id}/dish/list")
    public Result<List<UserDishListVO>> dishList(@PathVariable("id") Long id) {
        return Result.success(userDishBrowseService.listMerchantDishes(id));
    }
}
