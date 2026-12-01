package com.foodorder.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@TableName("order_after_sale_account")
@Getter
@Setter
public class OrderAfterSaleAccount {
    @TableId(type = IdType.INPUT) private Long orderId;
    private Integer protocolVersion;
    private String settlementRuleVersion;
    private Long rowVersion;
    private Long activeAfterSaleId;
    private Long refundedGoodsCents;
    private Long refundedPackagingCents;
    private Long refundedDeliveryCents;
    private Long refundedSubsidyCents;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
