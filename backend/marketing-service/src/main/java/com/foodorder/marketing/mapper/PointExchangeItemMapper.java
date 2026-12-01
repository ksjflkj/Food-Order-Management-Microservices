package com.foodorder.marketing.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.marketing.entity.PointExchangeItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface PointExchangeItemMapper extends BaseMapper<PointExchangeItem> {

    /**
     * 原子扣减库存，仅当库存足够时才扣减，返回影响行数用于判断是否兑换成功，防止并发超卖。
     */
    @Update("UPDATE point_exchange_item SET stock = stock - 1, update_time = NOW() "
            + "WHERE id = #{itemId} AND stock > 0")
    int decreaseStock(@Param("itemId") Long itemId);

    /**
     * 管理端调整兑换项库存/总量：以增量方式原子加减，避免「读取整行→回写 stock」把
     * 期间已被用户兑换扣减的库存"复活"造成超兑。delta 为负且余量不足时不生效（返回 0）。
     */
    @Update("UPDATE point_exchange_item "
            + "SET stock = stock + #{stockDelta}, "
            + "    total_stock = #{totalStock}, "
            + "    update_time = NOW() "
            + "WHERE id = #{itemId} AND stock + #{stockDelta} >= 0")
    int adjustStockByDelta(@Param("itemId") Long itemId,
                           @Param("stockDelta") Integer stockDelta,
                           @Param("totalStock") Integer totalStock);
}
