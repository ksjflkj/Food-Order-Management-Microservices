package com.foodorder.merchant.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.merchant.entity.MerchantAccount;
import com.foodorder.merchant.mapper.projection.AdminSettlementSummaryAggregate;
import com.foodorder.merchant.mapper.projection.MerchantAssistantSettlementAggregate;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.util.List;

@Mapper
public interface MerchantAccountMapper extends BaseMapper<MerchantAccount> {
    int ADMIN_SUMMARY_QUERY_TIMEOUT_SECONDS = 2;
    int ASSISTANT_SETTLEMENT_QUERY_TIMEOUT_SECONDS = 2;

    // 先以幂等写入锁定账户，避免首次建户时两个 FOR UPDATE 空读的间隙锁互相阻塞插入。
    @Insert("""
            INSERT INTO merchant_account (merchant_id) VALUES (#{merchantId})
            ON DUPLICATE KEY UPDATE merchant_id = #{merchantId}
            """)
    int ensureExists(@Param("merchantId") Long merchantId);

    @Select("SELECT COALESCE(SUM(available_balance), 0) AS totalAvailableBalance, "
            + "COALESCE(SUM(pending_balance), 0) AS totalPendingBalance, "
            + "COALESCE(SUM(settled_amount), 0) AS totalSettledAmount, "
            + "COALESCE(SUM(withdrawn_amount), 0) AS totalWithdrawnAmount "
            + "FROM merchant_account")
    @Options(timeout = ADMIN_SUMMARY_QUERY_TIMEOUT_SECONDS)
    AdminSettlementSummaryAggregate selectAdminSummaryAccountAggregate();

    @Select({
            "<script>",
            "SELECT COALESCE(SUM(available_balance), 0) AS availableBalance,",
            "COALESCE(SUM(pending_balance), 0) AS pendingBalance,",
            "COALESCE(SUM(settled_amount), 0) AS settledAmount,",
            "COALESCE(SUM(withdrawn_amount), 0) AS withdrawnAmount",
            "FROM merchant_account WHERE merchant_id IN",
            "<foreach collection='merchantIds' item='merchantId' open='(' separator=',' close=')'>",
            "#{merchantId}",
            "</foreach>",
            "</script>"
    })
    @Options(timeout = ASSISTANT_SETTLEMENT_QUERY_TIMEOUT_SECONDS)
    MerchantAssistantSettlementAggregate selectAssistantAggregate(
            @Param("merchantIds") List<Long> merchantIds
    );

    /**
     * 锁定商户资金账户行，作为该商户资金操作的串行化锚点。
     *
     * <p>用于结算/冲回：这两个动作是「先按 requestNo 判幂等、再加减余额、最后落流水」，
     * 判幂等与加余额之间存在窗口，并发同 requestNo 的两次调用会双双通过预检并各加一次钱。
     * 先锁住账户行可让同一商户的并发调用排队，后到者进入临界区时才做幂等判断。
     *
     * <p>还有一层 REPEATABLE READ 的考量：本方法是当前读，且必须是事务内的**第一次读**——
     * MySQL RR 的一致性快照建立于首次普通 select，若先做普通读再加锁，
     * 后续的幂等回查仍会落在旧快照上、看不到对手事务刚提交的流水。
     */
    @Select("SELECT * FROM merchant_account WHERE merchant_id = #{merchantId} FOR UPDATE")
    MerchantAccount selectByIdForUpdate(@Param("merchantId") Long merchantId);

    /**
     * 提现申请：原子冻结可用余额，仅当可用余额充足时成功，返回影响行数防止并发超额提现。
     */
    @Update("UPDATE merchant_account SET available_balance = available_balance - #{amount}, "
            + "pending_balance = pending_balance + #{amount}, update_time = NOW() "
            + "WHERE merchant_id = #{merchantId} AND available_balance >= #{amount}")
    int freezeForWithdraw(@Param("merchantId") Long merchantId, @Param("amount") BigDecimal amount);

    /**
     * 提现通过：原子将冻结金额转入已提现，仅当冻结金额充足时成功。
     */
    @Update("UPDATE merchant_account SET pending_balance = pending_balance - #{amount}, "
            + "withdrawn_amount = withdrawn_amount + #{amount}, update_time = NOW() "
            + "WHERE merchant_id = #{merchantId} AND pending_balance >= #{amount}")
    int confirmWithdraw(@Param("merchantId") Long merchantId, @Param("amount") BigDecimal amount);

    /**
     * 提现驳回：原子将冻结金额退回可用余额，仅当冻结金额充足时成功。
     */
    @Update("UPDATE merchant_account SET pending_balance = pending_balance - #{amount}, "
            + "available_balance = available_balance + #{amount}, update_time = NOW() "
            + "WHERE merchant_id = #{merchantId} AND pending_balance >= #{amount}")
    int releaseWithdraw(@Param("merchantId") Long merchantId, @Param("amount") BigDecimal amount);

    /**
     * 订单结算：原子增加可用余额与累计结算金额。
     */
    @Update("UPDATE merchant_account SET available_balance = available_balance + #{amount}, "
            + "settled_amount = settled_amount + #{amount}, update_time = NOW() "
            + "WHERE merchant_id = #{merchantId}")
    int settle(@Param("merchantId") Long merchantId, @Param("amount") BigDecimal amount);

    // 同事务已持有账户锁并抵扣追偿来源；仅减少现金，不再次减少逻辑应得。
    @Update("UPDATE merchant_account SET available_balance=available_balance-#{amount}, update_time=NOW() "
            + "WHERE merchant_id=#{merchantId} AND available_balance>=#{amount}")
    int deductReceivable(@Param("merchantId") Long merchantId, @Param("amount") BigDecimal amount);

    /**
     * 订单退款冲回：原子扣减可用余额与累计结算金额，仅当可用余额充足时成功。
     */
    @Update("UPDATE merchant_account SET available_balance = available_balance - #{amount}, "
            + "settled_amount = settled_amount - #{amount}, update_time = NOW() "
            + "WHERE merchant_id = #{merchantId} AND available_balance >= #{amount}")
    int reverse(@Param("merchantId") Long merchantId, @Param("amount") BigDecimal amount);
}
