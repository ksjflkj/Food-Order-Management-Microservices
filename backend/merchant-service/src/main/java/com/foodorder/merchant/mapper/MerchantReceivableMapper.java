package com.foodorder.merchant.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.merchant.entity.MerchantReceivable;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface MerchantReceivableMapper extends BaseMapper<MerchantReceivable> {
    @Select("SELECT * FROM merchant_receivable WHERE merchant_id=#{merchantId} AND remaining_cents>0 ORDER BY id LIMIT 500 FOR UPDATE")
    List<MerchantReceivable> lockOutstanding(@Param("merchantId") Long merchantId);
}
