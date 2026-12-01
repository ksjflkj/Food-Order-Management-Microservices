package com.foodorder.merchant.service.impl;

import com.foodorder.merchant.entity.MerchantSettlementItem;
import com.foodorder.merchant.entity.MerchantStatement;
import com.foodorder.merchant.vo.SettlementItemVO;
import com.foodorder.merchant.vo.SettlementStatementVO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

@Mapper
public interface SettlementVoMapper {
    SettlementVoMapper INSTANCE=Mappers.getMapper(SettlementVoMapper.class);
    SettlementItemVO item(MerchantSettlementItem entity);
    SettlementStatementVO statement(MerchantStatement entity);
}
