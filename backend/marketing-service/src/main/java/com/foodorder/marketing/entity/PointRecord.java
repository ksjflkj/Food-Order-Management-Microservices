package com.foodorder.marketing.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("point_record")
@Getter
@Setter
public class PointRecord {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String changeType;
    private Integer changePoints;
    private Integer balanceAfter;
    private String bizType;
    private Long bizId;
    private String remark;
    private LocalDateTime createTime;

}
