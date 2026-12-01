package com.foodorder.merchant.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.result.Result;
import com.foodorder.merchant.dto.UserMerchantQueryDTO;
import com.foodorder.merchant.service.UserBrowseService;
import com.foodorder.merchant.vo.UserMerchantDetailVO;
import com.foodorder.merchant.vo.UserMerchantVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/user/merchant")
public class UserBrowseController {
    private final UserBrowseService userBrowseService;

    public UserBrowseController(UserBrowseService userBrowseService) {
        this.userBrowseService = userBrowseService;
    }

    @GetMapping("/page")
    public Result<Page<UserMerchantVO>> page(UserMerchantQueryDTO queryDTO) {
        return Result.success(userBrowseService.pageMerchants(queryDTO));
    }

    @GetMapping("/{id}")
    public Result<UserMerchantDetailVO> detail(@PathVariable("id") Long id) {
        return Result.success(userBrowseService.getMerchantDetail(id));
    }
}
