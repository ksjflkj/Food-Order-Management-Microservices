package com.foodorder.marketing.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("point_exchange_order")
@Getter
@Setter
public class PointExchangeOrder {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private Long itemId;
    /** 该用户对同一兑换项的兑换序号，从 1 递增；与 uk_point_exchange_order_user_item_seq 共同保证每人限兑。 */
    private Long seq;
    private String itemName;
    private String itemType;
    private Integer pointsCost;
    private Long couponUserId;
    private String status;
    private String receiverName;
    private String receiverPhone;
    private String receiverAddress;
    private LocalDateTime createTime;

}
