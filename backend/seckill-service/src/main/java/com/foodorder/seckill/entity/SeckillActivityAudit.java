package com.foodorder.seckill.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("seckill_activity_audit")
@Getter
@Setter
public class SeckillActivityAudit {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long activityId;
    private String action;
    private String fromStatus;
    private String toStatus;
    private Long operatorId;
    private String operatorRole;
    private String reason;
    private LocalDateTime createTime;

}
