package com.foodorder.order.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
@Getter @Setter @TableName("order_pickup_credential")
public class OrderPickupCredential {
    @TableId(type = IdType.INPUT)
    private Long orderId;
    private String keyVersion;
    private String nonce;
    private String verificationDigest;
    private Integer generation;
    private Integer failureCount;
    private LocalDateTime lockedUntil;
    private LocalDateTime expiresAt;
    private LocalDateTime consumedAt;
    private LocalDateTime createTime;
}
