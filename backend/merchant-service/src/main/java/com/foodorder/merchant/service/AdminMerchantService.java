package com.foodorder.merchant.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.merchant.dto.AdminMerchantQueryDTO;
import com.foodorder.merchant.dto.MerchantAuditDTO;
import com.foodorder.merchant.dto.MerchantStatusDTO;
import com.foodorder.merchant.entity.Merchant;

public interface AdminMerchantService {
    Page<Merchant> pageMerchants(AdminMerchantQueryDTO queryDTO);

    void auditMerchant(MerchantAuditDTO dto);

    void updateMerchantStatus(MerchantStatusDTO dto);
}
