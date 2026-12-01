package com.foodorder.merchant.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.merchant.entity.MerchantSettlementRecord;
import com.foodorder.merchant.mapper.projection.AdminSettlementSummaryAggregate;
import com.foodorder.merchant.mapper.projection.MerchantAssistantSettlementAggregate;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface MerchantSettlementRecordMapper extends BaseMapper<MerchantSettlementRecord> {
    int ADMIN_ASSISTANT_QUERY_TIMEOUT_SECONDS = 2;
    int ADMIN_SUMMARY_QUERY_TIMEOUT_SECONDS = 2;
    int ASSISTANT_SETTLEMENT_QUERY_TIMEOUT_SECONDS = 2;

    // 当前读使已建立 RR 快照的调用方也能看到刚提交的退款终态；调用前必须持有账户锁。
    @Select("""
            SELECT * FROM merchant_settlement_record
            WHERE merchant_id = #{merchantId} AND biz_type = 'ORDER'
              AND biz_id = #{orderId} AND type = #{type}
            LIMIT 1 FOR UPDATE
            """)
    MerchantSettlementRecord selectOrderRecordForUpdate(@Param("merchantId") Long merchantId,
                                                        @Param("orderId") Long orderId,
                                                        @Param("type") String type);

    @Select("SELECT id, merchant_id, type, amount, create_time FROM merchant_settlement_record "
            + "ORDER BY create_time DESC, id DESC LIMIT #{limit}")
    @Options(timeout = ADMIN_ASSISTANT_QUERY_TIMEOUT_SECONDS)
    List<MerchantSettlementRecord> selectAdminAssistantRecentRecords(@Param("limit") int limit);

    @Select("SELECT "
            + "COALESCE(SUM(CASE WHEN type = 'ORDER_SETTLE' THEN amount ELSE 0 END), 0) AS todaySettlementAmount, "
            + "COALESCE(SUM(CASE WHEN type = 'ORDER_REFUND' THEN ABS(amount) ELSE 0 END), 0) AS todayRefundAmount "
            + "FROM merchant_settlement_record WHERE create_time >= #{periodStart}")
    @Options(timeout = ADMIN_SUMMARY_QUERY_TIMEOUT_SECONDS)
    AdminSettlementSummaryAggregate selectAdminSummaryTodayAggregate(
            @Param("periodStart") LocalDateTime periodStart
    );

    @Select({
            "<script>",
            "SELECT COALESCE(SUM(CASE WHEN type = 'ORDER_SETTLE' THEN amount ELSE 0 END), 0)",
            "AS periodSettlementAmount,",
            "COALESCE(SUM(CASE WHEN type = 'ORDER_REFUND' THEN ABS(amount) ELSE 0 END), 0)",
            "AS periodRefundAmount,",
            "COALESCE(SUM(CASE WHEN type = 'WITHDRAW_SUCCESS' THEN ABS(amount) ELSE 0 END), 0)",
            "AS periodWithdrawnAmount",
            "FROM merchant_settlement_record",
            "WHERE create_time &gt;= #{periodStart} AND merchant_id IN",
            "<foreach collection='merchantIds' item='merchantId' open='(' separator=',' close=')'>",
            "#{merchantId}",
            "</foreach>",
            "</script>"
    })
    @Options(timeout = ASSISTANT_SETTLEMENT_QUERY_TIMEOUT_SECONDS)
    MerchantAssistantSettlementAggregate selectAssistantPeriodAggregate(
            @Param("merchantIds") List<Long> merchantIds,
            @Param("periodStart") LocalDateTime periodStart
    );

    @Select({
            "<script>",
            "SELECT id, merchant_id, type, amount, create_time",
            "FROM merchant_settlement_record",
            "WHERE create_time &gt;= #{periodStart} AND merchant_id IN",
            "<foreach collection='merchantIds' item='merchantId' open='(' separator=',' close=')'>",
            "#{merchantId}",
            "</foreach>",
            "ORDER BY create_time DESC, id DESC LIMIT #{limit}",
            "</script>"
    })
    @Options(timeout = ASSISTANT_SETTLEMENT_QUERY_TIMEOUT_SECONDS)
    List<MerchantSettlementRecord> selectAssistantRecentRecords(
            @Param("merchantIds") List<Long> merchantIds,
            @Param("periodStart") LocalDateTime periodStart,
            @Param("limit") int limit
    );
}
