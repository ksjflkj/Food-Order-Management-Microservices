package com.foodorder.seckill.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("seckill_activity")
@Getter
@Setter
public class SeckillActivity {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long dishId;
    private Long merchantId;
    private String title;
    private String merchantNameSnapshot;
    private String dishNameSnapshot;
    private String dishImageSnapshot;
    private BigDecimal originalPriceSnapshot;
    private BigDecimal seckillPrice;
    private Integer totalStock;
    private Integer availableStock;
    private Integer perUserLimit;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private String status;
    private LocalDateTime submitTime;
    private Long reviewerId;
    private LocalDateTime reviewTime;
    private String reviewReason;
    private Integer warmedUp;
    private String warmupStatus;
    private Integer warmupRetryCount;
    private String warmupError;
    private String stockReservationNo;
    private String stockReservationStatus;
    private Integer stockReservationRetryCount;
    private LocalDateTime stockReservationNextRetryTime;
    private String stockReservationClaimToken;
    private LocalDateTime stockReservationClaimUntil;
    private String stockReservationError;
    private Integer stockReservedQuantity;
    private Integer stockReleasedQuantity;
    private String terminalFenceStatus;
    private LocalDateTime terminalFenceTime;
    @TableField(exist = false)
    private Long pendingMaterializationCount;
    @TableField(exist = false)
    private Long failedMaterializationCount;
    @TableField(exist = false)
    private String latestMaterializationError;
    @Version
    private Integer version;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

}
