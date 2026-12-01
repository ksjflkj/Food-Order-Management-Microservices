package com.foodorder.seckill.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record SeckillActivitySnapshot(
        Long id,
        Long dishId,
        Long merchantId,
        BigDecimal seckillPrice,
        LocalDateTime startTime,
        LocalDateTime endTime,
        String status,
        String merchantName,
        String dishName,
        String dishImage,
        BigDecimal originalPrice) {
    public SeckillActivitySnapshot(Long id, Long dishId, Long merchantId, BigDecimal seckillPrice,
                                   LocalDateTime startTime, LocalDateTime endTime, String status) {
        this(id, dishId, merchantId, seckillPrice, startTime, endTime, status,
                null, null, null, null);
    }

    public SeckillActivitySnapshot(Long id, Long dishId, Long merchantId, BigDecimal seckillPrice,
                                   LocalDateTime startTime, LocalDateTime endTime) {
        this(id, dishId, merchantId, seckillPrice, startTime, endTime, null,
                null, null, null, null);
    }
}
