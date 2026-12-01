package com.foodorder.order.service.impl;

import com.foodorder.order.entity.OrderQuote;
import com.foodorder.order.vo.OrderQuoteVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

@Mapper(unmappedTargetPolicy = ReportingPolicy.IGNORE)
interface OrderQuoteVoMapper {
    OrderQuoteVoMapper INSTANCE = Mappers.getMapper(OrderQuoteVoMapper.class);

    @Mapping(target = "expiresAt", expression = "java(quote.getExpiresAt().toInstant(java.time.ZoneOffset.UTC))")
    @Mapping(target = "canCreate", constant = "false")
    @Mapping(target = "reason", constant = "新计价下单尚未开放")
    OrderQuoteVO toVO(OrderQuote quote);
}
