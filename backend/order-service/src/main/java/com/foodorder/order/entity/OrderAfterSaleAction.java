package com.foodorder.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@TableName("order_after_sale_action")
@Getter
@Setter
public class OrderAfterSaleAction {
    @TableId(type = IdType.AUTO) private Long id;
    private Long orderId;
    private Long afterSaleId;
    private String requestNo;
    private String action;
    private String actorType;
    private Long actorId;
    private String requestDigest;
    private String reason;
    private String resultJson;
    private LocalDateTime createTime;
}
