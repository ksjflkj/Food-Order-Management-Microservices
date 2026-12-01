package com.foodorder.order.service.impl;

import com.foodorder.order.vo.OrderChargeVO;
import com.foodorder.order.entity.OrderChargeSnapshot;
import com.foodorder.order.entity.OrderItemAllocation;
import com.foodorder.order.entity.OrderQuote;
import com.foodorder.order.vo.OrderQuoteVO.QuoteItemVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

@Mapper(unmappedTargetPolicy = ReportingPolicy.IGNORE)
interface OrderPricingSnapshotMapper {
    OrderPricingSnapshotMapper INSTANCE = Mappers.getMapper(OrderPricingSnapshotMapper.class);

    @Mapping(target = "orderId", source = "orderId")
    OrderChargeSnapshot toCharge(OrderQuote quote, Long orderId);

    OrderChargeVO toChargeVO(OrderChargeSnapshot charge);
    OrderChargeVO toQuoteChargeVO(OrderQuote quote);

    @Mapping(target = "orderItemId", source = "orderItemId")
    @Mapping(target = "orderId", source = "orderId")
    @Mapping(target = "unitsJson", source = "unitsJson")
    OrderItemAllocation toAllocation(QuoteItemVO item, Long orderItemId, Long orderId, String unitsJson);
}
