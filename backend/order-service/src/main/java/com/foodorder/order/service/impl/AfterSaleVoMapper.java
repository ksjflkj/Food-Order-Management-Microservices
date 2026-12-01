package com.foodorder.order.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.order.entity.OrderAfterSale;
import com.foodorder.order.entity.OrderAfterSaleEffect;
import com.foodorder.order.entity.OrderAfterSaleItem;
import com.foodorder.order.vo.AfterSaleEffectVO;
import com.foodorder.order.vo.AfterSaleItemVO;
import com.foodorder.order.vo.AfterSalePreviewVO;
import com.foodorder.order.vo.AfterSaleVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

import java.util.List;

@Mapper(unmappedTargetPolicy = ReportingPolicy.IGNORE)
interface AfterSaleVoMapper {
    AfterSaleVoMapper INSTANCE = Mappers.getMapper(AfterSaleVoMapper.class);

    @Mapping(
            target = "evidenceFileIds",
            source = "evidenceFileIdsJson",
            qualifiedByName = "evidenceIds")
    AfterSaleVO sale(OrderAfterSale sale);

    @Named("evidenceIds")
    default List<Long> evidenceIds(String json) {
        try {
            return json == null
                    ? List.of()
                    : new ObjectMapper().readValue(json, new TypeReference<List<Long>>() {});
        } catch (Exception invalid) {
            throw new BusinessException("凭证索引无法读取，需核查");
        }
    }

    AfterSaleItemVO item(OrderAfterSaleItem item);

    AfterSaleItemVO item(AfterSaleAllocationCalculator.LinePlan item);

    AfterSalePreviewVO preview(AfterSaleAllocationCalculator.Plan plan);

    OrderAfterSaleItem itemEntity(AfterSaleAllocationCalculator.LinePlan plan);

    AfterSaleEffectVO effect(OrderAfterSaleEffect effect);

    @org.mapstruct.Mapping(target = "cumulativeRefundCents", ignore = true)
    com.foodorder.order.vo.AfterSaleRefundFactVO refundFact(OrderAfterSale sale);
}
