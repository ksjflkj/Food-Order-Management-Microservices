package com.foodorder.order.service.impl;

import com.foodorder.order.dto.PopularDishSalesRowDTO;
import com.foodorder.order.vo.PopularDishSalesVO;
import java.util.List;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

@Mapper(unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface PopularDishSalesVoMapper {
    PopularDishSalesVoMapper INSTANCE = Mappers.getMapper(PopularDishSalesVoMapper.class);
    List<PopularDishSalesVO.Item> toItems(List<PopularDishSalesRowDTO> rows);
}
