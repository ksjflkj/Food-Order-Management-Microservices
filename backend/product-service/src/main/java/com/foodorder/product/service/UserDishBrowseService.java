package com.foodorder.product.service;

import com.foodorder.product.vo.UserDishListVO;

import java.util.List;

public interface UserDishBrowseService {
    List<UserDishListVO> listMerchantDishes(Long merchantId);

    List<UserDishListVO> searchDishes(
            String keyword,
            Long merchantId,
            Long categoryId,
            Integer limit
    );

    UserDishListVO getDishDetail(Long dishId);
}
