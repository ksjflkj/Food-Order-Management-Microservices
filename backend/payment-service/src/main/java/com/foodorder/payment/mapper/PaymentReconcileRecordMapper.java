package com.foodorder.payment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.payment.entity.PaymentOrder;
import com.foodorder.payment.entity.PaymentReconcileRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface PaymentReconcileRecordMapper extends BaseMapper<PaymentReconcileRecord> {

    /** 积压计数走监控拓展的同步抹取，超时必须短：宁可报 NaN，不能拖死一整次 scrape。 */
    int DIFFERENCE_BACKLOG_QUERY_TIMEOUT_SECONDS = 2;

    /**
     * 待处置的对账差异行数（台账 R-4 的告警口径）。
     *
     * <p>差异行只有落库不算告警：{@code payment_callback_log} 里的审计事件只在结论
     * <b>发生变化</b>时补一条（否则一笔长期未处置的差异会每轮刷回日志），所以日志
     * 回答的是「刚刚发现了什么」，回答不了「现在还欠着多少笔没人管」。后者才是
     * 需要盯盘的量，只能从报告表当前状态数。
     *
     * <p>枚举差异值而不写 {@code NOT IN ('MATCHED','UNKNOWN')}：取补集会把以后新增的任何
     * verdict（包括本意不告警的中间态）自动当成差异计进指标。宁可新增值时必须显式
     * 改这里（{@code PaymentReconciliationServiceTest} 用
     * {@code PaymentReconciliationService.DIFFERENCE_VERDICTS} 与本条 SQL 对撞，把遗漏变成红用例），
     * 也不要静默抬高基线。
     *
     * <p>走 {@code idx_verdict_checked} 前缀，不回表。
     */
    @Select("""
            SELECT COUNT(*)
            FROM payment_reconcile_record
            WHERE verdict IN ('AMOUNT_MISMATCH',
                              'WALLET_DEBIT_MISSING',
                              'WALLET_TYPE_MISMATCH',
                              'ORDER_AMOUNT_MISMATCH',
                              'ORDER_SNAPSHOT_MISSING',
                              'ORDER_NOT_PAID')
            """)
    @Options(timeout = DIFFERENCE_BACKLOG_QUERY_TIMEOUT_SECONDS)
    Long countDifferenceBacklog();

    /**
     * 取一批待对账的余额支付单。返回的是 {@link PaymentOrder} 而非本表实体：取数的驱动条件是
     * <b>对账状态</b>（有没有对过、结论是不是终态），支付单只是被取出来的载荷，所以这条查询
     * 归在对账侧而不是支付单侧。
     *
     * <p>为什么必须 LEFT JOIN 而不是「按 paid_time 开个窗口扫一批」：窗口扫描每轮都从窗口头部
     * 取同样的 N 行，窗口内超过 N 行时永远推进不到后面，老数据一辈子对不上。挂上对账记录做
     * 反连接后，已出终态结论的行自然退出候选集，游标靠数据本身前移，不需要额外维护偏移量。
     *
     * <p>候选集的四条过滤都是防误报的硬条件：
     * <ul>
     *   <li>{@code channel = BALANCE}：只有余额渠道才走钱包扣款，MOCK 渠道没有钱包流水可勾稽；</li>
     *   <li>{@code amount > 0}：零金额支付单被 PaymentServiceImpl 直接判 PAID，<b>根本没调钱包</b>，
     *       放进来会整批报「钱包无扣款流水」，把真差异淹掉；</li>
     *   <li>{@code paid_time <= settledBefore}：订单侧的 markPaid 是异步补偿的，刚 PAID 的单子
     *       订单还可能停在 PENDING_PAYMENT——那是补偿任务的正常在途状态，不是差异；</li>
     *   <li>{@code paid_time IS NOT NULL}：迁移前的历史行没有支付时间，无法判断静置期，交由人工排查。</li>
     * </ul>
     *
     * <p>{@code MATCHED} 视为终态：支付单金额在 PAID 之后不再变化，钱包流水本身不可变，
     * 已勾兑平的行反复复核只是白烧钱包与订单服务的 QPS。非 MATCHED 的行按 {@code recheckBefore}
     * 定期复核——UNKNOWN 多半是下游抖动，下一轮就能出结论。
     */
    @Select("""
            SELECT p.*
            FROM payment_order p
            LEFT JOIN payment_reconcile_record r
                   ON r.pay_no = p.pay_no AND r.pay_attempt = p.pay_attempt
            WHERE p.status = #{paidStatus}
              AND p.channel = #{balanceChannel}
              AND p.amount > 0
              AND p.paid_time IS NOT NULL
              AND p.paid_time <= #{settledBefore}
              AND (r.id IS NULL
                   OR (r.verdict <> #{matchedVerdict} AND r.checked_time <= #{recheckBefore}))
            ORDER BY p.paid_time
            LIMIT #{limit}
            """)
    List<PaymentOrder> selectReconcileCandidates(
            @Param("paidStatus") String paidStatus,
            @Param("balanceChannel") String balanceChannel,
            @Param("matchedVerdict") String matchedVerdict,
            @Param("settledBefore") LocalDateTime settledBefore,
            @Param("recheckBefore") LocalDateTime recheckBefore,
            @Param("limit") int limit
    );
}
