package com.foodorder.product.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.product.dto.DishQueryDTO;
import com.foodorder.product.dto.DishSaveDTO;
import com.foodorder.product.dto.DishStatusDTO;
import com.foodorder.product.service.MerchantDishManageService;
import com.foodorder.product.vo.MerchantDishVO;
import com.foodorder.product.vo.MerchantOptionVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireUserId;

import java.util.List;

@RestController
@RequestMapping("/api/merchant/dish")
public class MerchantDishController {
    private final MerchantDishManageService merchantDishManageService;

    public MerchantDishController(MerchantDishManageService merchantDishManageService) {
        this.merchantDishManageService = merchantDishManageService;
    }

    @GetMapping("/merchants")
    public Result<List<MerchantOptionVO>> merchants(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId
    ) {
        return Result.success(merchantDishManageService.listManageableMerchants(requireUserId(userId)));
    }

    @GetMapping("/page")
    public Result<Page<MerchantDishVO>> page(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            DishQueryDTO query
    ) {
        return Result.success(merchantDishManageService.pageDishes(requireUserId(userId), query));
    }

    @PostMapping("/save")
    public Result<String> save(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @Valid @RequestBody DishSaveDTO dto
    ) {
        merchantDishManageService.saveDish(requireUserId(userId), dto);
        return Result.successMessage("保存成功");
    }

    @PostMapping("/status")
    public Result<String> status(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @Valid @RequestBody DishStatusDTO dto
    ) {
        merchantDishManageService.updateDishStatus(requireUserId(userId), dto);
        return Result.successMessage("状态更新成功");
    }

}
