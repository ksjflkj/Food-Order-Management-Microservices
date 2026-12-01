package com.foodorder.order.service.impl;

import com.foodorder.order.vo.FulfillmentResolutionVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Mapper(unmappedTargetPolicy = ReportingPolicy.ERROR)
interface FulfillmentResolutionVoMapper {
    FulfillmentResolutionVoMapper INSTANCE = Mappers.getMapper(FulfillmentResolutionVoMapper.class);

    @Mapping(target = "createdAt", source = "createdAtUtc")
    FulfillmentResolutionVO.Link link(FulfillmentResolutionLedger.LinkRow row);

    @Mapping(target = "createdAt", source = "createdAtUtc")
    FulfillmentResolutionVO.Compensation compensation(
            FulfillmentResolutionLedger.CompensationRow row);

    default OffsetDateTime utc(LocalDateTime value) {
        return value == null ? null : value.atOffset(ZoneOffset.UTC);
    }
}
