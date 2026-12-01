package com.foodorder.merchant.service.impl;

import com.foodorder.merchant.dto.BusinessRuleSaveDTO;
import com.foodorder.merchant.entity.MerchantBusinessRule;
import com.foodorder.merchant.vo.BusinessRuleVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

@Mapper(unmappedTargetPolicy = ReportingPolicy.ERROR)
interface BusinessRuleVoMapper {
    BusinessRuleVoMapper INSTANCE = Mappers.getMapper(BusinessRuleVoMapper.class);
    @Mapping(target = "version", source = "entity.ruleVersion")
    @Mapping(target = "configuration", source = "configuration")
    BusinessRuleVO toVo(MerchantBusinessRule entity, BusinessRuleSaveDTO configuration);
}
