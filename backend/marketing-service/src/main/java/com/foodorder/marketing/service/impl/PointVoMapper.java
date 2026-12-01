package com.foodorder.marketing.service.impl;

import com.foodorder.marketing.entity.PointExchangeItem;
import com.foodorder.marketing.entity.PointExchangeOrder;
import com.foodorder.marketing.vo.PointExchangeItemVO;
import com.foodorder.marketing.vo.PointExchangeOrderVO;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

/**
 * 积分兑换实体 → VO 的纯同名字段映射，实现由 MapStruct 编译期生成。
 *
 * <p>runtimeStatus（按时间/库存实时计算）与 couponType/couponValue/couponMinAmount
 * （按 couponId 回查优惠券表）由 PointServiceImpl 在映射后填充，
 * 因此 unmappedTargetPolicy=IGNORE（详见 docs/2026-08-16-代码简化-Lombok引入与推广方案.md 第 9 节）。
 */
@Mapper(unmappedTargetPolicy = ReportingPolicy.IGNORE)
interface PointVoMapper {

    PointVoMapper INSTANCE = Mappers.getMapper(PointVoMapper.class);

    PointExchangeItemVO toExchangeItemVO(PointExchangeItem item);

    PointExchangeOrderVO toExchangeOrderVO(PointExchangeOrder order);
}
