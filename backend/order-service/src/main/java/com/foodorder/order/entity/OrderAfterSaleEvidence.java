package com.foodorder.order.entity;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
@Getter
@Setter
@TableName("order_after_sale_evidence")
public class OrderAfterSaleEvidence {
    @TableId(type=IdType.AUTO) private Long id;
    private Long orderId;
    private Long userId;
    private String requestNo;
    private String requestDigest;
    private String storageKey;
    private String status;
    private String contentType;
    private Long byteSize;
    private String contentSha256;
    private Long boundAfterSaleId;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
