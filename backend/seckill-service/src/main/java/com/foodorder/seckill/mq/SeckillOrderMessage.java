package com.foodorder.seckill.mq;

import java.io.Serializable;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 秒杀落单消息体：预扣成功后发往 RocketMQ，由消费者异步落库。
 * seckillNo 是幂等键，贯穿"预扣 → 消息 → 落库 → 查询结果"整条链路。
 */
@Getter
@Setter
public class SeckillOrderMessage implements Serializable {
    private static final long serialVersionUID = 1L;

    private String seckillNo;
    private Long activityId;
    private Long dishId;
    private Long merchantId;
    private Long userId;
    private Long addressId;
    private String contactName;
    private String contactPhone;
    private String deliveryAddress;
    private String remark;
    private String merchantName;
    private String dishName;
    private String dishImage;
    private BigDecimal originalPrice;
    private Integer quantity;
    private BigDecimal seckillPrice;
    private BigDecimal amount;

    public SeckillOrderMessage() {
    }

}
