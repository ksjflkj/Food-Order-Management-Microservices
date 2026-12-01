package com.foodorder.marketing.entity;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
@Getter
@Setter
@TableName("point_order_reward_fact")
public class PointOrderRewardFact {
    @TableId(type=IdType.INPUT)
    private Long orderId;
    private Long userId;
    private Long goodsPaidCents;
    private Long refundedGoodsCents;
    private Integer reversedPoints;
    private Boolean awardReceived;
    private String awardRequestNo;
    private String awardDigest;
    private Integer awardedPoints;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
