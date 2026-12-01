package com.foodorder.merchant.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.merchant.entity.MerchantSettlementHold;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface MerchantSettlementHoldMapper extends BaseMapper<MerchantSettlementHold> {
    @Select("SELECT * FROM merchant_settlement_hold WHERE order_id=#{orderId} ORDER BY hold_no FOR UPDATE")
    List<MerchantSettlementHold> lockOrder(@Param("orderId") Long orderId);
}
