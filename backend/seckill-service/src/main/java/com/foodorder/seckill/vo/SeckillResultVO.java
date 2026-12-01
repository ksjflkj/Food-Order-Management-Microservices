package com.foodorder.seckill.vo;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 秒杀下单即时返回：预扣成功后请求立即返回"排队中"，真正落库由 MQ 消费者异步完成。
 * 前端拿 seckillNo 轮询 /api/seckill/result/{seckillNo} 查最终结果。
 */
@Getter
@Setter
public class SeckillResultVO {
    private String seckillNo;
    private String status;
    private String message;
    private Long orderId;
    private String orderNo;
    private LocalDateTime expireTime;

    public SeckillResultVO() {
    }

    public SeckillResultVO(String seckillNo, String status, String message) {
        this(seckillNo, status, message, null, null, null);
    }

    public SeckillResultVO(
            String seckillNo,
            String status,
            String message,
            Long orderId,
            String orderNo,
            LocalDateTime expireTime) {
        this.seckillNo = seckillNo;
        this.status = status;
        this.message = message;
        this.orderId = orderId;
        this.orderNo = orderNo;
        this.expireTime = expireTime;
    }

}
