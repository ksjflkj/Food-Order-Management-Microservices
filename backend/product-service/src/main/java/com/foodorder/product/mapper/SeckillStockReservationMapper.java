package com.foodorder.product.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.product.entity.SeckillStockReservation;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface SeckillStockReservationMapper extends BaseMapper<SeckillStockReservation> {
    @Select("""
            SELECT *
            FROM seckill_stock_reservation
            WHERE reservation_no = #{reservationNo}
            """)
    SeckillStockReservation selectByReservationNo(
            @Param("reservationNo") String reservationNo);

    @Select("""
            SELECT *
            FROM seckill_stock_reservation
            WHERE reservation_no = #{reservationNo}
            FOR UPDATE
            """)
    SeckillStockReservation selectByReservationNoForUpdate(
            @Param("reservationNo") String reservationNo);

    @Update("""
            UPDATE seckill_stock_reservation
            SET consumed_quantity = consumed_quantity + #{quantity},
                status = CASE
                    WHEN consumed_quantity + released_quantity + #{quantity} = reserved_quantity
                    THEN 'CLOSED'
                    ELSE status
                END,
                update_time = NOW()
            WHERE id = #{reservationId}
              AND status IN ('ACTIVE', 'CLOSED')
              AND consumed_quantity + released_quantity + #{quantity} <= reserved_quantity
            """)
    int increaseConsumedIfAvailable(
            @Param("reservationId") Long reservationId,
            @Param("quantity") Integer quantity);

    @Update("""
            UPDATE seckill_stock_reservation
            SET released_quantity = released_quantity + #{quantity},
                status = 'CLOSED',
                update_time = NOW()
            WHERE id = #{reservationId}
              AND status IN ('ACTIVE', 'CLOSED')
              AND consumed_quantity + released_quantity + #{quantity} <= reserved_quantity
            """)
    int releaseUnsoldIfAvailable(
            @Param("reservationId") Long reservationId,
            @Param("quantity") Integer quantity);

    @Update("""
            UPDATE seckill_stock_reservation
            SET consumed_quantity = consumed_quantity - #{quantity},
                released_quantity = released_quantity + #{quantity},
                update_time = NOW()
            WHERE id = #{reservationId}
              AND consumed_quantity >= #{quantity}
              AND consumed_quantity + released_quantity <= reserved_quantity
            """)
    int reverseConsumption(
            @Param("reservationId") Long reservationId,
            @Param("quantity") Integer quantity);

    @Update("""
            UPDATE seckill_stock_reservation
            SET consumed_quantity = consumed_quantity - #{quantity},
                update_time = NOW()
            WHERE id = #{reservationId}
              AND consumed_quantity >= #{quantity}
              AND consumed_quantity + released_quantity <= reserved_quantity
            """)
    int reopenConsumption(
            @Param("reservationId") Long reservationId,
            @Param("quantity") Integer quantity);

    @Update("""
            UPDATE seckill_stock_reservation
            SET released_quantity = released_quantity + #{quantity},
                update_time = NOW()
            WHERE id = #{reservationId}
              AND consumed_quantity + released_quantity + #{quantity} <= reserved_quantity
            """)
    int releaseReopenedConsumption(
            @Param("reservationId") Long reservationId,
            @Param("quantity") Integer quantity);
}
