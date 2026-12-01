package com.foodorder.payment.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 钱包支付三方对账结论（台账 R-4）。
 *
 * <p>一行对应一个「支付单 + 支付尝试」的最新结论，由 {@code uk_pay_no_attempt} 收敛：
 * 对账是纯读取动作、可反复执行，同一笔的复核应当覆盖结论而不是追加流水。
 * 需要「差异第一次被发现的时间」看 {@code createTime}，「最近一次核对」看 {@code checkedTime}。
 */
@TableName("payment_reconcile_record")
@Getter
@Setter
public class PaymentReconcileRecord {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String payNo;
    /** 支付尝试序号。钱包幂等键按尝试隔离，故对账也必须按尝试分开，不能只按支付单。 */
    private Integer payAttempt;
    private Long orderId;
    private Long userId;
    /** 钱包扣款幂等请求号，即本次对账的入口键。 */
    private String walletRequestNo;
    private String verdict;
    private BigDecimal paymentAmount;
    /** 钱包流水金额；未查到流水或钱包不可用时为空。 */
    private BigDecimal walletAmount;
    /** 订单快照金额；未查到快照或订单服务不可用时为空。 */
    private BigDecimal orderAmount;
    private String detail;
    private LocalDateTime checkedTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

}
