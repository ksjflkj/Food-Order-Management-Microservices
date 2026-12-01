package com.foodorder.product.service;

import com.foodorder.product.dto.SeckillStockConsumeDTO;
import com.foodorder.product.dto.SeckillStockReleaseDTO;
import com.foodorder.product.dto.SeckillStockReserveDTO;
import com.foodorder.product.vo.SeckillStockReservationVO;

public interface SeckillStockReservationService {
    SeckillStockReservationVO reserve(SeckillStockReserveDTO dto);

    SeckillStockReservationVO consume(String reservationNo, SeckillStockConsumeDTO dto);

    SeckillStockReservationVO releaseUnsold(
            String reservationNo, SeckillStockReleaseDTO dto);

    SeckillStockReservationVO reopen(String reservationNo, String seckillNo);

    SeckillStockReservationVO reverse(String reservationNo, String seckillNo);
}
