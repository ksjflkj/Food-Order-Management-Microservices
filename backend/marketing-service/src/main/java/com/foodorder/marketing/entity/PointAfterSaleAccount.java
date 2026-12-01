package com.foodorder.marketing.entity;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
@Getter
@Setter
@TableName("point_after_sale_account")
public class PointAfterSaleAccount {
    @TableId(type=IdType.INPUT)
    private Long userId;
    private Integer pendingDebt;
    private LocalDateTime updateTime;
}
