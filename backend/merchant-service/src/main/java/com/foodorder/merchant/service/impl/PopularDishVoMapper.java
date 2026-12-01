package com.foodorder.merchant.service.impl;

import com.foodorder.merchant.client.dto.PopularDishSnapshotDTO;
import com.foodorder.merchant.vo.PopularDishRankingVO;
import java.math.BigDecimal;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

@Mapper(unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface PopularDishVoMapper {
    PopularDishVoMapper INSTANCE = Mappers.getMapper(PopularDishVoMapper.class);

    @Mapping(target = "dishId", source = "dish.id")
    @Mapping(target = "dishName", source = "dish.name")
    @Mapping(target = "merchantId", source = "dish.merchantId")
    @Mapping(target = "image", source = "dish.image")
    @Mapping(target = "price", source = "price")
    PopularDishRankingVO.Item toItem(PopularDishSnapshotDTO dish, String shopName,
                                    BigDecimal price, boolean hasSpecs, Long salesQuantity);
}
