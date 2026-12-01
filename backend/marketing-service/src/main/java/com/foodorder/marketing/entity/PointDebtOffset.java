package com.foodorder.marketing.entity;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
@Getter
@Setter
@TableName("point_debt_offset")
public class PointDebtOffset {
    @TableId(type=IdType.AUTO)
    private Long id;
    private Long adjustmentId;
    private Long userId;
    private Integer offsetPoints;
    private String creditSource;
    private LocalDateTime createTime;
}
