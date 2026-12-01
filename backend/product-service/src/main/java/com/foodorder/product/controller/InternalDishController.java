package com.foodorder.product.controller;

import com.foodorder.common.result.Result;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.product.dto.SeckillStockConsumeDTO;
import com.foodorder.product.dto.SeckillStockReleaseDTO;
import com.foodorder.product.dto.SeckillStockReserveDTO;
import com.foodorder.product.dto.StockBatchItemDTO;
import com.foodorder.product.dto.StockBatchRequestDTO;
import com.foodorder.product.service.InternalDishQueryService;
import com.foodorder.product.service.SeckillStockReservationService;
import com.foodorder.product.vo.InternalDishSnapshotVO;
import com.foodorder.product.vo.SeckillStockReservationVO;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/internal/product")
public class InternalDishController {
    private final InternalDishQueryService internalDishQueryService;
    private final SeckillStockReservationService seckillStockReservationService;

    @Autowired
    public InternalDishController(
            InternalDishQueryService internalDishQueryService,
            SeckillStockReservationService seckillStockReservationService
    ) {
        this.internalDishQueryService = internalDishQueryService;
        this.seckillStockReservationService = seckillStockReservationService;
    }

    // Kept for existing direct callers; Spring uses the two-argument constructor above.
    public InternalDishController(InternalDishQueryService internalDishQueryService) {
        this(internalDishQueryService, null);
    }

    @GetMapping("/dishes")
    public Result<List<InternalDishSnapshotVO>> dishes(@RequestParam("ids") List<Long> ids) {
        return Result.success(internalDishQueryService.listByIds(ids));
    }

    @GetMapping("/dish-count")
    public Result<Long> dishCount() {
        return Result.success(internalDishQueryService.countDishes());
    }

    // orderId 为必需的幂等键：与 /stock/restore 对称，Feign 超时后调用方可安全重试而不会二次扣减。
    @PostMapping("/stock/deduct")
    public Result<String> deductStock(
            @RequestParam("orderId") Long orderId,
            @RequestParam("dishId") Long dishId,
            @RequestParam("quantity") Integer quantity
    ) {
        internalDishQueryService.deductStock(orderId, dishId, quantity);
        return Result.successMessage("扣减库存成功");
    }

    @PostMapping("/stock/restore")
    public Result<String> restoreStock(
            @RequestParam("orderId") Long orderId,
            @RequestParam("dishId") Long dishId,
            @RequestParam("quantity") Integer quantity
    ) {
        internalDishQueryService.restoreStock(orderId, dishId, quantity);
        return Result.successMessage("恢复库存成功");
    }

    /**
     * Batch normal-order stock deduction.  The legacy single-dish endpoint is
     * intentionally retained for older service versions and operational tools.
     */
    @PostMapping("/stock/deduct-batch")
    public Result<String> deductStockBatch(
            @Valid @RequestBody StockBatchRequestDTO request
    ) {
        internalDishQueryService.deductStockBatch(
                request.getOrderId(), toQuantityMap(request));
        return Result.successMessage("批量扣减库存成功");
    }

    /**
     * Batch normal-order stock restore.  It uses the same idempotent restore
     * fences as the legacy endpoint, but performs one transactional command.
     */
    @PostMapping("/stock/restore-batch")
    public Result<String> restoreStockBatch(
            @Valid @RequestBody StockBatchRequestDTO request
    ) {
        internalDishQueryService.restoreStockBatch(
                request.getOrderId(), toQuantityMap(request));
        return Result.successMessage("批量恢复库存成功");
    }

    private Map<Long, Integer> toQuantityMap(StockBatchRequestDTO request) {
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        for (StockBatchItemDTO item : request.getItems()) {
            Integer previous = quantities.putIfAbsent(item.getDishId(), item.getQuantity());
            if (previous != null) {
                try {
                    quantities.put(item.getDishId(), Math.addExact(previous, item.getQuantity()));
                } catch (ArithmeticException ex) {
                    throw new BusinessException("库存数量过大");
                }
            }
        }
        return quantities;
    }

    @PostMapping("/stock/seckill/reservations")
    public Result<SeckillStockReservationVO> reserveSeckillStock(
            @Valid @RequestBody SeckillStockReserveDTO dto
    ) {
        return Result.success(seckillStockReservationService.reserve(dto));
    }

    @PostMapping("/stock/seckill/reservations/{reservationNo}/consumptions")
    public Result<SeckillStockReservationVO> consumeSeckillStock(
            @PathVariable("reservationNo") String reservationNo,
            @Valid @RequestBody SeckillStockConsumeDTO dto
    ) {
        return Result.success(seckillStockReservationService.consume(reservationNo, dto));
    }

    @PostMapping("/stock/seckill/reservations/{reservationNo}/release-unsold")
    public Result<SeckillStockReservationVO> releaseUnsoldSeckillStock(
            @PathVariable("reservationNo") String reservationNo,
            @Valid @RequestBody SeckillStockReleaseDTO dto
    ) {
        return Result.success(
                seckillStockReservationService.releaseUnsold(reservationNo, dto));
    }

    @PostMapping(
            "/stock/seckill/reservations/{reservationNo}/consumptions/{seckillNo}/reopen")
    public Result<SeckillStockReservationVO> reopenSeckillStock(
            @PathVariable("reservationNo") String reservationNo,
            @PathVariable("seckillNo") String seckillNo
    ) {
        return Result.success(
                seckillStockReservationService.reopen(reservationNo, seckillNo));
    }

    @PostMapping(
            "/stock/seckill/reservations/{reservationNo}/consumptions/{seckillNo}/reverse")
    public Result<SeckillStockReservationVO> reverseSeckillStock(
            @PathVariable("reservationNo") String reservationNo,
            @PathVariable("seckillNo") String seckillNo
    ) {
        return Result.success(
                seckillStockReservationService.reverse(reservationNo, seckillNo));
    }
}
