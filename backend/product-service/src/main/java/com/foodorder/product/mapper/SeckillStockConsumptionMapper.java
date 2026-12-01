package com.foodorder.product.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.product.entity.SeckillStockConsumption;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface SeckillStockConsumptionMapper extends BaseMapper<SeckillStockConsumption> {
    @Select("""
            SELECT *
            FROM seckill_stock_consumption
            WHERE seckill_no = #{seckillNo}
            """)
    SeckillStockConsumption selectBySeckillNo(@Param("seckillNo") String seckillNo);

    @Select("""
            SELECT *
            FROM seckill_stock_consumption
            WHERE seckill_no = #{seckillNo}
            FOR UPDATE
            """)
    SeckillStockConsumption selectBySeckillNoForUpdate(
            @Param("seckillNo") String seckillNo);

    @Update("""
            UPDATE seckill_stock_consumption
            SET status = 'REVERSED',
                update_time = NOW()
            WHERE id = #{consumptionId}
              AND status = 'CONSUMED'
            """)
    int markReversedIfConsumed(@Param("consumptionId") Long consumptionId);

    @Update("""
            UPDATE seckill_stock_consumption
            SET status = 'REOPENED',
                update_time = NOW()
            WHERE id = #{consumptionId}
              AND status = 'CONSUMED'
            """)
    int markReopenedIfConsumed(@Param("consumptionId") Long consumptionId);

    @Update("""
            UPDATE seckill_stock_consumption
            SET status = 'REVERSED',
                update_time = NOW()
            WHERE id = #{consumptionId}
              AND status = 'REOPENED'
            """)
    int markReversedIfReopened(@Param("consumptionId") Long consumptionId);
}
