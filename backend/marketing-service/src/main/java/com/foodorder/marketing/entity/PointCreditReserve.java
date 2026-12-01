package com.foodorder.marketing.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
@TableName("point_credit_reserve")
public class PointCreditReserve {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String creditSource;
    private Integer reservedPoints;
    private Integer remainingPoints;
    private Integer releasedPoints;
    private LocalDateTime nextCheckAt;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
