package com.foodorder.merchant.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter
@Setter
@TableName("merchant_statement")
public class MerchantStatement {
    @TableId(type=IdType.AUTO) private Long id;
    private Long merchantId;
    private LocalDate periodDate;
    private String timeZone;
    private LocalDateTime startUtc;
    private LocalDateTime endUtc;
    private Long cutoffId;
    private Long cursorId;
    private String status;
    private String openingJson;
    private String closingJson;
    private LocalDateTime createTime;
    private LocalDateTime completedAt;
}

