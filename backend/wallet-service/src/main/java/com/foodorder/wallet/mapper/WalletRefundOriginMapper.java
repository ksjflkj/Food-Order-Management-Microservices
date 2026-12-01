package com.foodorder.wallet.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.wallet.entity.WalletRefundOrigin;
import com.foodorder.wallet.entity.WalletTransaction;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;

@Mapper
public interface WalletRefundOriginMapper extends BaseMapper<WalletRefundOrigin> {
    @Select("SELECT * FROM wallet_transaction WHERE request_no=#{requestNo} FOR UPDATE")
    WalletTransaction lockOriginal(@Param("requestNo") String requestNo);
    @Select("""
            SELECT COALESCE(SUM(t.amount),0) FROM wallet_transaction t
            LEFT JOIN wallet_refund_origin o ON o.refund_transaction_id=t.id
            WHERE t.user_id=#{userId} AND t.type='REFUND'
              AND (o.original_pay_transaction_id=#{payId}
                OR (o.refund_transaction_id IS NULL AND t.request_no=#{legacyReversalRequestNo}))
            FOR UPDATE
            """)
    BigDecimal refunded(@Param("userId") Long userId, @Param("payId") Long payId,
                        @Param("legacyReversalRequestNo") String legacyReversalRequestNo);
    @Select("""
            SELECT COUNT(*) FROM wallet_transaction t
            LEFT JOIN wallet_refund_origin o ON o.refund_transaction_id=t.id
            WHERE t.user_id=#{userId} AND t.biz_no=#{bizNo} AND t.type='REFUND'
              AND o.refund_transaction_id IS NULL
              AND t.request_no NOT REGEXP '^WALLET_REVERSAL_ORDER_[0-9]+_ATTEMPT_[0-9]+$'
            FOR UPDATE
            """)
    long countAmbiguousLegacyRefunds(@Param("userId") Long userId, @Param("bizNo") String bizNo);
}
