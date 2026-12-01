package com.foodorder.order.service.impl;

import com.foodorder.order.entity.OrderFulfillmentAgreement;
import com.foodorder.order.entity.OrderFulfillmentEstimate;
import com.foodorder.order.entity.OrderFulfillmentEstimateChange;
import com.foodorder.order.entity.OrderFulfillmentPromise;
import com.foodorder.order.vo.FulfillmentEstimateChangeVO;
import com.foodorder.order.vo.FulfillmentPromiseVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Mapper(unmappedTargetPolicy = ReportingPolicy.ERROR)
interface FulfillmentPromiseVoMapper {
    FulfillmentPromiseVoMapper INSTANCE = Mappers.getMapper(FulfillmentPromiseVoMapper.class);

    @Mapping(target = "enrolled", constant = "true")
    @Mapping(target = "acceptedAt", source = "promise.acceptedAtUtc")
    @Mapping(target = "promisedReadyAt", source = "promise.promisedReadyAtUtc")
    @Mapping(target = "promisedDeliveryAt", source = "promise.promisedDeliveryAtUtc")
    @Mapping(target = "estimatedReadyAt", source = "estimate.readyAtUtc")
    @Mapping(target = "estimatedDeliveryAt", source = "estimate.deliveryAtUtc")
    FulfillmentPromiseVO summary(OrderFulfillmentAgreement agreement, OrderFulfillmentPromise promise, OrderFulfillmentEstimate estimate);

    @Mapping(target = "previousReadyAt", source = "previousReadyAtUtc")
    @Mapping(target = "previousDeliveryAt", source = "previousDeliveryAtUtc")
    @Mapping(target = "readyAt", source = "readyAtUtc")
    @Mapping(target = "deliveryAt", source = "deliveryAtUtc")
    @Mapping(target = "createdAt", source = "createdAtUtc")
    FulfillmentEstimateChangeVO change(OrderFulfillmentEstimateChange change);

    default OffsetDateTime utc(LocalDateTime value) { return value == null ? null : value.atOffset(ZoneOffset.UTC); }
}
