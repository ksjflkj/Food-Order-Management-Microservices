package com.foodorder.merchant.service.impl;

import com.foodorder.merchant.entity.MerchantSettlementAdjustment;
import com.foodorder.merchant.entity.MerchantSettlementHold;
import com.foodorder.merchant.vo.AfterSaleSettlementAdjustmentVO;
import com.foodorder.merchant.vo.SettlementAdjustmentVO;
import com.foodorder.merchant.vo.SettlementHoldVO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

@Mapper
public interface MerchantAfterSaleVoMapper {
    MerchantAfterSaleVoMapper INSTANCE = Mappers.getMapper(MerchantAfterSaleVoMapper.class);

    SettlementHoldVO hold(MerchantSettlementHold entity);

    SettlementAdjustmentVO adjustment(MerchantSettlementAdjustment entity);

    @org.mapstruct.Mapping(target = "remainingDebtCents", ignore = true)
    AfterSaleSettlementAdjustmentVO adjustmentDetail(MerchantSettlementAdjustment entity);
}
