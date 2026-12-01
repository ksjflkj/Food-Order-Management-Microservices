package com.foodorder.product.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.product.dto.SeckillStockConsumeDTO;
import com.foodorder.product.dto.SeckillStockReleaseDTO;
import com.foodorder.product.dto.SeckillStockReserveDTO;
import com.foodorder.product.entity.Dish;
import com.foodorder.product.entity.SeckillStockConsumption;
import com.foodorder.product.entity.SeckillStockRelease;
import com.foodorder.product.entity.SeckillStockReservation;
import com.foodorder.product.mapper.DishMapper;
import com.foodorder.product.mapper.SeckillStockConsumptionMapper;
import com.foodorder.product.mapper.SeckillStockReleaseMapper;
import com.foodorder.product.mapper.SeckillStockReservationMapper;
import com.foodorder.product.service.SeckillStockReservationService;
import com.foodorder.product.vo.SeckillStockReservationVO;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

@Service
public class SeckillStockReservationServiceImpl implements SeckillStockReservationService {
    private static final String ACTIVE = "ACTIVE";
    private static final String CLOSED = "CLOSED";
    private static final String CONSUMED = "CONSUMED";
    private static final String REOPENED = "REOPENED";
    private static final String REVERSED = "REVERSED";
    private static final String UNSOLD = "UNSOLD";

    private final DishMapper dishMapper;
    private final SeckillStockReservationMapper reservationMapper;
    private final SeckillStockConsumptionMapper consumptionMapper;
    private final SeckillStockReleaseMapper releaseMapper;

    public SeckillStockReservationServiceImpl(
            DishMapper dishMapper,
            SeckillStockReservationMapper reservationMapper,
            SeckillStockConsumptionMapper consumptionMapper,
            SeckillStockReleaseMapper releaseMapper
    ) {
        this.dishMapper = dishMapper;
        this.reservationMapper = reservationMapper;
        this.consumptionMapper = consumptionMapper;
        this.releaseMapper = releaseMapper;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SeckillStockReservationVO reserve(SeckillStockReserveDTO dto) {
        requireReserve(dto);
        String reservationNo = dto.getReservationNo();

        SeckillStockReservation existing =
                reservationMapper.selectByReservationNo(reservationNo);
        if (existing != null) {
            return reservationFact(existing, dto);
        }

        Dish dish = dishMapper.selectById(dto.getDishId());
        if (dish == null || dish.getStock() == null) {
            throw new BusinessException("菜品不存在");
        }

        SeckillStockReservation reservation = new SeckillStockReservation();
        reservation.setReservationNo(reservationNo);
        reservation.setActivityId(dto.getActivityId());
        reservation.setDishId(dto.getDishId());
        reservation.setReservedQuantity(dto.getQuantity());
        reservation.setConsumedQuantity(0);
        reservation.setReleasedQuantity(0);
        reservation.setUnlimitedStock(dish.getStock() < 0);
        reservation.setStatus(ACTIVE);

        try {
            if (reservationMapper.insert(reservation) <= 0) {
                throw new BusinessException("库存预占写入失败");
            }
        } catch (DuplicateKeyException duplicate) {
            existing = reservationMapper.selectByReservationNoForUpdate(reservationNo);
            if (existing == null) {
                throw new BusinessException(503, "库存预占重复请求未找到事实", OutcomeStatus.UNKNOWN);
            }
            return reservationFact(existing, dto);
        }

        if (dishMapper.reserveStockIfEnough(dto.getDishId(), dto.getQuantity()) <= 0) {
            throw new BusinessException("库存不足");
        }
        return toVO(reservation);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SeckillStockReservationVO consume(
            String reservationNo, SeckillStockConsumeDTO dto) {
        requireText(reservationNo, "reservationNo", 80);
        requireConsume(dto);

        SeckillStockReservation reservation =
                reservationMapper.selectByReservationNoForUpdate(reservationNo);
        if (reservation == null) {
            throw new BusinessException("库存预占不存在");
        }

        SeckillStockConsumption existing =
                consumptionMapper.selectBySeckillNo(dto.getSeckillNo());
        if (existing != null) {
            ensureConsumptionPayload(existing, reservation, dto);
            return toVO(reservation);
        }
        // CLOSED only fences the unsold portion. Accepted seckill orders may consume
        // the capacity left after that close while the quantity update guards the limit.
        if (remaining(reservation) < dto.getQuantity()) {
            throw new BusinessException("预占库存不足");
        }

        SeckillStockConsumption consumption = new SeckillStockConsumption();
        consumption.setReservationId(reservation.getId());
        consumption.setSeckillNo(dto.getSeckillNo());
        consumption.setOrderId(dto.getOrderId());
        consumption.setQuantity(dto.getQuantity());
        consumption.setStatus(CONSUMED);
        try {
            if (consumptionMapper.insert(consumption) <= 0) {
                throw new BusinessException("库存消费写入失败");
            }
        } catch (DuplicateKeyException duplicate) {
            existing = consumptionMapper.selectBySeckillNoForUpdate(dto.getSeckillNo());
            if (existing == null) {
                throw new BusinessException("库存消费重复请求未找到事实");
            }
            ensureConsumptionPayload(existing, reservation, dto);
            return toVO(reservation);
        }

        int beforeConsumed = quantityOrZero(reservation.getConsumedQuantity());
        int updated = reservationMapper.increaseConsumedIfAvailable(
                reservation.getId(), dto.getQuantity());
        if (updated <= 0) {
            throw new BusinessException("预占库存不足");
        }
        if (dishMapper.increaseReservedSales(
                reservation.getDishId(), dto.getQuantity()) <= 0) {
            throw new BusinessException("菜品不存在");
        }

        applyConsumed(reservation, beforeConsumed, dto.getQuantity());
        return toVO(reservation);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SeckillStockReservationVO releaseUnsold(
            String reservationNo, SeckillStockReleaseDTO dto) {
        requireText(reservationNo, "reservationNo", 80);
        requireRelease(dto);
        if (!UNSOLD.equals(dto.getReleaseType())) {
            throw new BusinessException("releaseType 必须为 UNSOLD");
        }

        SeckillStockReservation reservation =
                reservationMapper.selectByReservationNoForUpdate(reservationNo);
        if (reservation == null) {
            throw new BusinessException("库存预占不存在");
        }

        SeckillStockRelease existing = releaseMapper.selectByReleaseNo(dto.getReleaseNo());
        if (existing != null) {
            ensureReleasePayload(existing, reservation, dto);
            return toVO(reservation);
        }
        if (remaining(reservation) < dto.getQuantity()) {
            throw new BusinessException("可释放库存不足");
        }

        SeckillStockRelease release = new SeckillStockRelease();
        release.setReservationId(reservation.getId());
        release.setReleaseNo(dto.getReleaseNo());
        release.setReleaseType(UNSOLD);
        release.setQuantity(dto.getQuantity());
        try {
            if (releaseMapper.insert(release) <= 0) {
                throw new BusinessException("库存释放写入失败");
            }
        } catch (DuplicateKeyException duplicate) {
            existing = releaseMapper.selectByReleaseNoForUpdate(dto.getReleaseNo());
            if (existing == null) {
                throw new BusinessException("库存释放重复请求未找到事实");
            }
            ensureReleasePayload(existing, reservation, dto);
            return toVO(reservation);
        }

        int beforeReleased = quantityOrZero(reservation.getReleasedQuantity());
        if (reservationMapper.releaseUnsoldIfAvailable(
                reservation.getId(), dto.getQuantity()) <= 0) {
            throw new BusinessException("可释放库存不足");
        }
        if (dto.getQuantity() > 0
                && dishMapper.releaseReservedStock(
                reservation.getDishId(), dto.getQuantity()) <= 0) {
            throw new BusinessException("菜品不存在");
        }

        applyReleased(reservation, beforeReleased, dto.getQuantity());
        reservation.setStatus(CLOSED);
        return toVO(reservation);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SeckillStockReservationVO reopen(
            String reservationNo, String seckillNo) {
        requireText(reservationNo, "reservationNo", 80);
        requireText(seckillNo, "seckillNo", 50);

        SeckillStockReservation reservation =
                reservationMapper.selectByReservationNoForUpdate(reservationNo);
        if (reservation == null) {
            throw new BusinessException("库存预占不存在");
        }

        SeckillStockConsumption consumption =
                consumptionMapper.selectBySeckillNoForUpdate(seckillNo);
        requireMatchingConsumption(reservation, consumption);
        if (REOPENED.equals(consumption.getStatus())) {
            return toVO(reservation);
        }
        if (REVERSED.equals(consumption.getStatus())) {
            return toVO(reservation);
        }
        if (!CONSUMED.equals(consumption.getStatus())) {
            throw new BusinessException("消费状态冲突");
        }

        if (consumptionMapper.markReopenedIfConsumed(consumption.getId()) <= 0) {
            throw new BusinessException("消费状态冲突");
        }
        int quantity = positiveQuantity(consumption.getQuantity(), "消费数量");
        int beforeConsumed = quantityOrZero(reservation.getConsumedQuantity());
        if (reservationMapper.reopenConsumption(
                reservation.getId(), quantity) <= 0) {
            throw new BusinessException("消费重新开放失败");
        }
        if (dishMapper.decreaseReservedSales(
                reservation.getDishId(), quantity) <= 0) {
            throw new BusinessException("菜品不存在");
        }
        applyReopened(reservation, beforeConsumed, quantity);
        return toVO(reservation);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SeckillStockReservationVO reverse(
            String reservationNo, String seckillNo) {
        requireText(reservationNo, "reservationNo", 80);
        requireText(seckillNo, "seckillNo", 50);

        SeckillStockReservation reservation =
                reservationMapper.selectByReservationNoForUpdate(reservationNo);
        if (reservation == null) {
            throw new BusinessException("库存预占不存在");
        }

        SeckillStockConsumption consumption =
                consumptionMapper.selectBySeckillNoForUpdate(seckillNo);
        requireMatchingConsumption(reservation, consumption);
        if (REVERSED.equals(consumption.getStatus())) {
            return toVO(reservation);
        }
        if (REOPENED.equals(consumption.getStatus())) {
            return reverseReopened(reservation, consumption);
        }
        if (!CONSUMED.equals(consumption.getStatus())) {
            throw new BusinessException("消费状态冲突");
        }

        int marked = consumptionMapper.markReversedIfConsumed(consumption.getId());
        if (marked <= 0) {
            SeckillStockConsumption refreshed =
                    consumptionMapper.selectBySeckillNo(seckillNo);
            if (refreshed != null
                    && Objects.equals(refreshed.getReservationId(), reservation.getId())
                    && REVERSED.equals(refreshed.getStatus())) {
                return toVO(reservation);
            }
            throw new BusinessException("消费状态冲突");
        }

        int quantity = positiveQuantity(consumption.getQuantity(), "消费数量");
        int beforeConsumed = quantityOrZero(reservation.getConsumedQuantity());
        int beforeReleased = quantityOrZero(reservation.getReleasedQuantity());
        if (reservationMapper.reverseConsumption(
                reservation.getId(), quantity) <= 0) {
            throw new BusinessException("消费冲正失败");
        }
        if (dishMapper.releaseReservedStock(
                reservation.getDishId(), quantity) <= 0) {
            throw new BusinessException("菜品不存在");
        }
        if (dishMapper.decreaseReservedSales(
                reservation.getDishId(), quantity) <= 0) {
            throw new BusinessException("菜品不存在");
        }

        applyReversed(reservation, beforeConsumed, beforeReleased, quantity);
        return toVO(reservation);
    }

    private SeckillStockReservationVO reverseReopened(
            SeckillStockReservation reservation,
            SeckillStockConsumption consumption) {
        int quantity = positiveQuantity(consumption.getQuantity(), "消费数量");
        long remaining = remaining(reservation);
        if (remaining != 0 && remaining < quantity) {
            throw new BusinessException("消费冲正数量冲突");
        }
        if (consumptionMapper.markReversedIfReopened(consumption.getId()) <= 0) {
            throw new BusinessException("消费状态冲突");
        }
        // The terminal activity release may already have absorbed this reopened unit.
        if (remaining == 0) {
            return toVO(reservation);
        }
        int beforeReleased = quantityOrZero(reservation.getReleasedQuantity());
        if (reservationMapper.releaseReopenedConsumption(
                reservation.getId(), quantity) <= 0) {
            throw new BusinessException("消费冲正失败");
        }
        if (dishMapper.releaseReservedStock(
                reservation.getDishId(), quantity) <= 0) {
            throw new BusinessException("菜品不存在");
        }
        applyReleased(reservation, beforeReleased, quantity);
        return toVO(reservation);
    }

    private void requireMatchingConsumption(
            SeckillStockReservation reservation,
            SeckillStockConsumption consumption) {
        if (consumption == null) {
            throw new BusinessException("库存消费不存在");
        }
        if (!Objects.equals(reservation.getId(), consumption.getReservationId())) {
            throw new BusinessException("库存消费业务键冲突");
        }
    }

    private void requireReserve(SeckillStockReserveDTO dto) {
        if (dto == null) {
            throw new BusinessException("预占请求不能为空");
        }
        requireText(dto.getReservationNo(), "reservationNo", 80);
        positive(dto.getActivityId(), "activityId");
        positive(dto.getDishId(), "dishId");
        positive(dto.getQuantity(), "quantity");
    }

    private void requireConsume(SeckillStockConsumeDTO dto) {
        if (dto == null) {
            throw new BusinessException("消费请求不能为空");
        }
        requireText(dto.getSeckillNo(), "seckillNo", 50);
        positive(dto.getQuantity(), "quantity");
        if (dto.getOrderId() != null) {
            positive(dto.getOrderId(), "orderId");
        }
    }

    private void requireRelease(SeckillStockReleaseDTO dto) {
        if (dto == null) {
            throw new BusinessException("释放请求不能为空");
        }
        requireText(dto.getReleaseNo(), "releaseNo", 100);
        requireText(dto.getReleaseType(), "releaseType", 20);
        nonNegative(dto.getQuantity(), "quantity");
    }

    private void ensureConsumptionPayload(
            SeckillStockConsumption existing,
            SeckillStockReservation reservation,
            SeckillStockConsumeDTO dto
    ) {
        if (!Objects.equals(existing.getReservationId(), reservation.getId())
                || !Objects.equals(existing.getSeckillNo(), dto.getSeckillNo())
                || !Objects.equals(existing.getQuantity(), dto.getQuantity())
                || !Objects.equals(existing.getOrderId(), dto.getOrderId())) {
            throw new BusinessException("库存消费业务键冲突");
        }
    }

    private void ensureReleasePayload(
            SeckillStockRelease existing,
            SeckillStockReservation reservation,
            SeckillStockReleaseDTO dto
    ) {
        if (!Objects.equals(existing.getReservationId(), reservation.getId())
                || !Objects.equals(existing.getReleaseNo(), dto.getReleaseNo())
                || !Objects.equals(existing.getReleaseType(), UNSOLD)
                || !Objects.equals(existing.getQuantity(), dto.getQuantity())) {
            throw new BusinessException("库存释放业务键冲突");
        }
    }

    private SeckillStockReservationVO reservationFact(
            SeckillStockReservation existing, SeckillStockReserveDTO dto) {
        if (!Objects.equals(existing.getActivityId(), dto.getActivityId())
                || !Objects.equals(existing.getDishId(), dto.getDishId())
                || !Objects.equals(existing.getReservedQuantity(), dto.getQuantity())) {
            throw new BusinessException(409, "库存预占业务键冲突", OutcomeStatus.UNKNOWN);
        }
        return toVO(existing);
    }

    private long remaining(SeckillStockReservation reservation) {
        long reserved = quantityOrZero(reservation.getReservedQuantity());
        long consumed = quantityOrZero(reservation.getConsumedQuantity());
        long released = quantityOrZero(reservation.getReleasedQuantity());
        if (reserved < 0 || consumed < 0 || released < 0 || consumed + released > reserved) {
            throw new BusinessException("库存预占账本不变量损坏");
        }
        return reserved - consumed - released;
    }

    private SeckillStockReservationVO toVO(SeckillStockReservation reservation) {
        if (reservation == null) {
            throw new BusinessException("库存预占不存在");
        }
        int reserved = nonNegativeValue(reservation.getReservedQuantity(), "reservedQuantity");
        int consumed = nonNegativeValue(reservation.getConsumedQuantity(), "consumedQuantity");
        int released = nonNegativeValue(reservation.getReleasedQuantity(), "releasedQuantity");
        if ((long) consumed + released > reserved) {
            throw new BusinessException("库存预占账本不变量损坏");
        }

        SeckillStockReservationVO vo = new SeckillStockReservationVO();
        vo.setId(reservation.getId());
        vo.setReservationNo(reservation.getReservationNo());
        vo.setActivityId(reservation.getActivityId());
        vo.setDishId(reservation.getDishId());
        vo.setReservedQuantity(reserved);
        vo.setConsumedQuantity(consumed);
        vo.setReleasedQuantity(released);
        vo.setStatus(reservation.getStatus() == null ? ACTIVE : reservation.getStatus());
        vo.setUnlimitedStock(Boolean.TRUE.equals(reservation.getUnlimitedStock()));
        return vo;
    }

    private void applyConsumed(
            SeckillStockReservation reservation, int before, int quantity) {
        if (quantityOrZero(reservation.getConsumedQuantity()) == before) {
            reservation.setConsumedQuantity(before + quantity);
        }
        int consumed = quantityOrZero(reservation.getConsumedQuantity());
        int released = quantityOrZero(reservation.getReleasedQuantity());
        int reserved = quantityOrZero(reservation.getReservedQuantity());
        if ((long) consumed + released >= reserved) {
            reservation.setStatus(CLOSED);
        }
    }

    private void applyReleased(
            SeckillStockReservation reservation, int before, int quantity) {
        if (quantityOrZero(reservation.getReleasedQuantity()) == before) {
            reservation.setReleasedQuantity(before + quantity);
        }
    }

    private void applyReversed(
            SeckillStockReservation reservation,
            int beforeConsumed,
            int beforeReleased,
            int quantity
    ) {
        if (quantityOrZero(reservation.getConsumedQuantity()) == beforeConsumed) {
            reservation.setConsumedQuantity(beforeConsumed - quantity);
        }
        if (quantityOrZero(reservation.getReleasedQuantity()) == beforeReleased) {
            reservation.setReleasedQuantity(beforeReleased + quantity);
        }
    }

    private void applyReopened(
            SeckillStockReservation reservation,
            int beforeConsumed,
            int quantity) {
        if (quantityOrZero(reservation.getConsumedQuantity()) == beforeConsumed) {
            reservation.setConsumedQuantity(beforeConsumed - quantity);
        }
    }

    private void requireText(String value, String field, int maxLength) {
        if (value == null || value.trim().isEmpty() || value.length() > maxLength) {
            throw new BusinessException(field + " 参数不合法");
        }
    }

    private void positive(Long value, String field) {
        if (value == null || value <= 0) {
            throw new BusinessException(field + " 必须大于0");
        }
    }

    private void positive(Integer value, String field) {
        if (value == null || value <= 0) {
            throw new BusinessException(field + " 必须大于0");
        }
    }

    private void nonNegative(Integer value, String field) {
        if (value == null || value < 0) {
            throw new BusinessException(field + " 不能小于0");
        }
    }

    private int positiveQuantity(Integer value, String field) {
        positive(value, field);
        return value;
    }

    private int nonNegativeValue(Integer value, String field) {
        if (value == null || value < 0) {
            throw new BusinessException(field + " 不能小于0");
        }
        return value;
    }

    private int quantityOrZero(Integer value) {
        return value == null ? 0 : value;
    }
}
