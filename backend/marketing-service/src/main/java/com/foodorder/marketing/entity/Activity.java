package com.foodorder.marketing.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("activity")
@Getter
@Setter
public class Activity {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String name;
    private String description;
    private String rules;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private Long merchantId;
    private String status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

}
