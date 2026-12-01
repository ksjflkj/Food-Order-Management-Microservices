package com.foodorder.seckill.client;

import com.foodorder.common.result.Result;
import com.foodorder.seckill.client.dto.ProductDishSnapshotDTO;
import com.foodorder.seckill.client.dto.ProductSeckillConsumptionDTO;
import com.foodorder.seckill.client.dto.SeckillStockReservationDTO;
import com.foodorder.seckill.client.dto.SeckillStockReleaseRequestDTO;
import com.foodorder.seckill.client.dto.SeckillStockReserveRequestDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "product-service", contextId = "seckillProductInternalClient")
public interface ProductInternalClient {
    @GetMapping("/internal/product/dishes")
    Result<List<ProductDishSnapshotDTO>> listDishes(@RequestParam("ids") List<Long> ids);

    @PostMapping("/internal/product/stock/seckill/reservations")
    Result<SeckillStockReservationDTO> reserveSeckillStock(
            @RequestBody SeckillStockReserveRequestDTO request);

    @PostMapping("/internal/product/stock/seckill/reservations/{reservationNo}/consumptions")
    Result<SeckillStockReservationDTO> consumeSeckillReservation(
            @PathVariable("reservationNo") String reservationNo,
            @RequestBody ProductSeckillConsumptionDTO request);

    @PostMapping(
            "/internal/product/stock/seckill/reservations/{reservationNo}/release-unsold")
    Result<SeckillStockReservationDTO> releaseUnsoldSeckillStock(
            @PathVariable("reservationNo") String reservationNo,
            @RequestBody SeckillStockReleaseRequestDTO request);

    @PostMapping(
            "/internal/product/stock/seckill/reservations/{reservationNo}"
                    + "/consumptions/{seckillNo}/reopen")
    Result<SeckillStockReservationDTO> reopenSeckillReservation(
            @PathVariable("reservationNo") String reservationNo,
            @PathVariable("seckillNo") String seckillNo);

    @PostMapping(
            "/internal/product/stock/seckill/reservations/{reservationNo}"
                    + "/consumptions/{seckillNo}/reverse")
    Result<SeckillStockReservationDTO> reverseSeckillReservation(
            @PathVariable("reservationNo") String reservationNo,
            @PathVariable("seckillNo") String seckillNo);
}
