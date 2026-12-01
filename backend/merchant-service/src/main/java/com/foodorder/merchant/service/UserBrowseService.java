package com.foodorder.merchant.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.merchant.dto.UserMerchantQueryDTO;
import com.foodorder.merchant.vo.UserMerchantDetailVO;
import com.foodorder.merchant.vo.UserMerchantVO;

public interface UserBrowseService {
    Page<UserMerchantVO> pageMerchants(UserMerchantQueryDTO queryDTO);

    UserMerchantDetailVO getMerchantDetail(Long merchantId);
}
