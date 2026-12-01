package com.foodorder.merchant.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.merchant.entity.Merchant;
import com.foodorder.merchant.entity.MerchantBusinessRule;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface MerchantBusinessRuleMapper extends BaseMapper<MerchantBusinessRule> {
    @Select("SELECT * FROM merchant_business_rule WHERE merchant_id = #{merchantId} ORDER BY rule_version DESC LIMIT 1")
    @Options(timeout = 2)
    MerchantBusinessRule latest(@Param("merchantId") Long merchantId);

    @Select("SELECT * FROM merchant WHERE id = #{merchantId} AND user_id = #{userId} FOR UPDATE")
    @Options(timeout = 2)
    Merchant lockOwnedMerchant(@Param("merchantId") Long merchantId, @Param("userId") Long userId);

    @Select("SELECT * FROM merchant_business_rule WHERE merchant_id = #{merchantId} ORDER BY rule_version DESC LIMIT 1 FOR UPDATE")
    @Options(timeout = 2)
    MerchantBusinessRule latestForUpdate(@Param("merchantId") Long merchantId);
}
