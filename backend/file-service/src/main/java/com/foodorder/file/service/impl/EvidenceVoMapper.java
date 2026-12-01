package com.foodorder.file.service.impl;

import com.foodorder.file.client.dto.EvidencePermitDTO;
import com.foodorder.file.vo.EvidenceFileVO;
import org.mapstruct.Mapper;
import org.mapstruct.factory.Mappers;

@Mapper
interface EvidenceVoMapper {
    EvidenceVoMapper INSTANCE=Mappers.getMapper(EvidenceVoMapper.class);
    EvidenceFileVO file(EvidencePermitDTO permit);
}
