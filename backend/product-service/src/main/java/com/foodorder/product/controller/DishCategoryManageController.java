package com.foodorder.product.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.product.dto.DishCategorySaveDTO;
import com.foodorder.product.entity.DishCategory;
import com.foodorder.product.service.MerchantDishManageService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireUserId;

import java.util.List;

@RestController
@RequestMapping("/api/merchant/dish-category")
public class DishCategoryManageController {
    private final MerchantDishManageService merchantDishManageService;

    public DishCategoryManageController(MerchantDishManageService merchantDishManageService) {
        this.merchantDishManageService = merchantDishManageService;
    }

    @GetMapping("/list")
    public Result<List<DishCategory>> list(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestParam Long merchantId
    ) {
        return Result.success(merchantDishManageService.listCategories(requireUserId(userId), merchantId));
    }

    @PostMapping("/save")
    public Result<String> save(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @Valid @RequestBody DishCategorySaveDTO dto
    ) {
        merchantDishManageService.saveCategory(requireUserId(userId), dto);
        return Result.successMessage("保存成功");
    }

    @DeleteMapping("/{id}")
    public Result<String> delete(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id
    ) {
        merchantDishManageService.deleteCategory(requireUserId(userId), id);
        return Result.successMessage("删除成功");
    }

}
