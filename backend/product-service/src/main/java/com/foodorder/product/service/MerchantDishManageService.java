package com.foodorder.product.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.product.dto.DishCategorySaveDTO;
import com.foodorder.product.dto.DishQueryDTO;
import com.foodorder.product.dto.DishSaveDTO;
import com.foodorder.product.dto.DishStatusDTO;
import com.foodorder.product.entity.DishCategory;
import com.foodorder.product.vo.MerchantDishVO;
import com.foodorder.product.vo.MerchantOptionVO;

import java.util.List;

public interface MerchantDishManageService {
    List<Long> listManageableMerchantIds(Long userId);

    List<MerchantOptionVO> listManageableMerchants(Long userId);

    Page<MerchantDishVO> pageDishes(Long userId, DishQueryDTO query);

    List<MerchantDishVO> listDishes(Long userId, Long merchantId, Integer status);

    void saveDish(Long userId, DishSaveDTO dto);

    void updateDishStatus(Long userId, DishStatusDTO dto);

    List<DishCategory> listCategories(Long userId, Long merchantId);

    void saveCategory(Long userId, DishCategorySaveDTO dto);

    void deleteCategory(Long userId, Long id);
}
