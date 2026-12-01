package com.foodorder.marketing.entity;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
@Getter
@Setter
@TableName("point_after_sale_adjustment")
public class PointAfterSaleAdjustment {
    @TableId(type=IdType.AUTO)
    private Long id;
    private String afterSaleNo;
    private Long orderId;
    private Long userId;
    private String requestNo;
    private String requestDigest;
    private Long goodsRefundCents;
    private Integer reversedPoints;
    private Integer balanceDebit;
    private Integer debtAdded;
    private Integer remainingDebt;
    private Boolean beforeAward;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
