package com.foodorder.merchant.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.merchant.entity.MerchantWithdraw;
import com.foodorder.merchant.mapper.projection.AdminSettlementSummaryAggregate;
import com.foodorder.merchant.mapper.projection.MerchantAssistantSettlementAggregate;
import com.foodorder.merchant.mapper.projection.AdminAssistantWithdrawAggregate;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface MerchantWithdrawMapper extends BaseMapper<MerchantWithdraw> {
    int ADMIN_ASSISTANT_QUERY_TIMEOUT_SECONDS = 2;
    int ADMIN_SUMMARY_QUERY_TIMEOUT_SECONDS = 2;
    int ASSISTANT_SETTLEMENT_QUERY_TIMEOUT_SECONDS = 2;

    @Select("SELECT "
            + "COUNT(CASE WHEN status = 'PENDING' THEN 1 END) AS pendingWithdrawCount, "
            + "COALESCE(SUM(CASE WHEN status = 'PENDING' THEN amount ELSE 0 END), 0) AS pendingWithdrawAmount, "
            + "COUNT(CASE WHEN status = 'APPROVED' THEN 1 END) AS approvedWithdrawCount, "
            + "COALESCE(SUM(CASE WHEN status = 'APPROVED' THEN amount ELSE 0 END), 0) AS approvedWithdrawAmount, "
            + "COUNT(CASE WHEN status = 'REJECTED' THEN 1 END) AS rejectedWithdrawCount "
            + "FROM merchant_withdraw")
    @Options(timeout = ADMIN_SUMMARY_QUERY_TIMEOUT_SECONDS)
    AdminSettlementSummaryAggregate selectAdminSummaryWithdrawAggregate();

    @Select("SELECT COUNT(*) AS pendingCount, COALESCE(SUM(amount), 0) AS pendingAmount, "
            + "MIN(create_time) AS oldestApplicationTime FROM merchant_withdraw WHERE status = 'PENDING'")
    @Options(timeout = ADMIN_ASSISTANT_QUERY_TIMEOUT_SECONDS)
    AdminAssistantWithdrawAggregate selectAdminAssistantPendingAggregate();

    @Select("SELECT id, merchant_id, amount, status, create_time FROM merchant_withdraw "
            + "WHERE status = 'PENDING' ORDER BY create_time ASC, id ASC LIMIT #{limit}")
    @Options(timeout = ADMIN_ASSISTANT_QUERY_TIMEOUT_SECONDS)
    List<MerchantWithdraw> selectAdminAssistantPendingQueue(@Param("limit") int limit);

    @Select({
            "<script>",
            "SELECT COUNT(*) AS pendingWithdrawCount,",
            "COALESCE(SUM(amount), 0) AS pendingWithdrawAmount",
            "FROM merchant_withdraw WHERE status = 'PENDING' AND merchant_id IN",
            "<foreach collection='merchantIds' item='merchantId' open='(' separator=',' close=')'>",
            "#{merchantId}",
            "</foreach>",
            "</script>"
    })
    @Options(timeout = ASSISTANT_SETTLEMENT_QUERY_TIMEOUT_SECONDS)
    MerchantAssistantSettlementAggregate selectAssistantPendingAggregate(
            @Param("merchantIds") List<Long> merchantIds
    );

    /**
     * 原子推进提现状态：仅当当前状态为 PENDING 时才更新为目标状态，返回影响行数用于判断是否抢到本次审核，
     * 防止并发/重复审核导致重复放款或重复退款。
     */
    @Update("UPDATE merchant_withdraw SET status = #{targetStatus}, reject_reason = #{rejectReason}, "
            + "update_time = NOW() WHERE id = #{id} AND status = 'PENDING'")
    int updateStatusFromPending(@Param("id") Long id,
                                @Param("targetStatus") String targetStatus,
                                @Param("rejectReason") String rejectReason);
}
