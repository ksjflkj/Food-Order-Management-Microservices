package com.foodorder.order.service.impl;

import com.foodorder.order.entity.OrderAfterSaleEvidence;
import com.foodorder.order.vo.EvidenceDraftVO;
import com.foodorder.order.vo.EvidencePermitVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

@Mapper
public interface EvidenceVoMapper {
    EvidenceVoMapper INSTANCE = Mappers.getMapper(EvidenceVoMapper.class);

    @Mapping(target = "fileId", source = "id")
    EvidencePermitVO permit(OrderAfterSaleEvidence entity);

    @Mapping(target = "fileId", source = "id")
    EvidenceDraftVO draft(OrderAfterSaleEvidence entity);
}
