package com.foodorder.merchant.service.impl;

import com.foodorder.merchant.entity.Merchant;
import com.foodorder.merchant.vo.MerchantManageVO;
import com.foodorder.merchant.vo.UserMerchantDetailVO;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

@Mapper(unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface MerchantVoMapper {
    MerchantVoMapper INSTANCE = Mappers.getMapper(MerchantVoMapper.class);

    MerchantManageVO toManage(Merchant merchant);

    List<MerchantManageVO> toManageList(List<Merchant> merchants);

    @Mapping(target = "isOpen", defaultValue = "1")
    @Mapping(target = "phone", ignore = true)
    UserMerchantDetailVO toDetail(Merchant merchant);
}
