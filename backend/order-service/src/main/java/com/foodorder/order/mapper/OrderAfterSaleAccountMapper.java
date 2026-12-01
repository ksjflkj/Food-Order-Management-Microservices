package com.foodorder.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.order.entity.OrderAfterSaleAccount;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface OrderAfterSaleAccountMapper extends BaseMapper<OrderAfterSaleAccount> {
    @Select("SELECT * FROM order_after_sale_account WHERE order_id=#{id} FOR UPDATE")
    OrderAfterSaleAccount lock(@Param("id") Long id);

    @Select("SELECT EXISTS(SELECT 1 FROM order_settlement_release_authorization WHERE order_id=#{id})")
    boolean settlementReleaseAuthorized(@Param("id") Long id);

    @Insert("""
            INSERT INTO order_settlement_release_authorization(order_id,merchant_id,rule_version,account_version,authorized_at)
            VALUES(#{id},#{merchantId},#{ruleVersion},#{version},#{now})
            """)
    int authorizeSettlementRelease(@Param("id") Long id, @Param("merchantId") Long merchantId,
            @Param("ruleVersion") String ruleVersion, @Param("version") Long version,
            @Param("now") java.time.LocalDateTime now);

    @Select("""
            SELECT EXISTS(SELECT 1 FROM order_after_sale WHERE order_id=#{id}
              AND status IN ('REQUESTED','ARBITRATING','REFUND_PENDING','REFUND_PROCESSING'))
              OR EXISTS(SELECT 1 FROM order_after_sale_effect WHERE order_id=#{id}
                AND effect_kind IN ('FREEZE','MERCHANT_ADJUSTMENT') AND status<>'SUCCESS')
            """)
    boolean hasPendingSettlementAfterSale(@Param("id") Long id);

    @Select("""
            SELECT EXISTS(SELECT 1 FROM order_after_sale s JOIN order_after_sale_handling h ON h.after_sale_id=s.id
              WHERE s.order_id=#{id} AND s.status='REJECTED'
                AND (h.arbitration_due_at IS NULL OR h.arbitration_due_at>=#{now}))
            """)
    boolean hasOpenArbitrationWindow(@Param("id") Long id, @Param("now") java.time.LocalDateTime now);
}
