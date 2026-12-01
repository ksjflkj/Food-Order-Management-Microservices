package com.foodorder.wallet.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.wallet.entity.WalletTransaction;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;

@Mapper
public interface WalletTransactionMapper extends BaseMapper<WalletTransaction> {

    /**
     * 汇总某用户在某业务单号下已退金额，与 {@link #sumPaidForUpdate} 一样走锁定读。
     *
     * <p>【必须 FOR UPDATE 的原因】MySQL REPEATABLE READ 下普通 SELECT 读事务快照：
     * 并发退款事务 B 的快照若建立于事务 A 提交之前，即使 B 在 sumPaidForUpdate 上
     * 等锁、拿到锁后继续执行，这里的普通 SELECT 仍读旧快照、看不到 A 刚提交的 REFUND 行，
     * 两个事务会双双通过「累计退款 ≤ 实付」校验，合计超额退款。
     * 锁定读读的是最新已提交版本，与串行化锁同源，快照间隙即被消除。
     */
    @Select("""
            SELECT COALESCE(SUM(amount), 0)
            FROM wallet_transaction
            WHERE user_id = #{userId}
              AND biz_no = #{bizNo}
              AND type = 'REFUND'
            FOR UPDATE
            """)
    BigDecimal sumRefundedForUpdate(@Param("userId") Long userId,
                                    @Param("bizNo") String bizNo);

    /**
     * 汇总某用户在某业务单号下的实付金额，并对命中的扣款行加排他锁。
     *
     * <p>加锁的目的是让同一 bizNo 的并发退款串行：两个并发退款若都先读到「已退 0」，
     * 各自的校验都会通过，合计就超额了。锁 PAY 行而非 REFUND 行，是因为退款校验时
     * REFUND 行可能还不存在（无行可锁），而 PAY 行是这笔业务必然已存在的锚点。
     */
    @Select("""
            SELECT COALESCE(SUM(amount), 0)
            FROM wallet_transaction
            WHERE user_id = #{userId}
              AND biz_no = #{bizNo}
              AND type = 'PAY'
            FOR UPDATE
            """)
    BigDecimal sumPaidForUpdate(@Param("userId") Long userId, @Param("bizNo") String bizNo);
}
