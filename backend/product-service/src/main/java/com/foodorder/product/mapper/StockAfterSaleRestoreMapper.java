package com.foodorder.product.mapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.product.entity.StockAfterSaleRestore;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
@Mapper
public interface StockAfterSaleRestoreMapper extends BaseMapper<StockAfterSaleRestore> {
    @Select("SELECT COALESCE(SUM(quantity),0) FROM stock_after_sale_restore WHERE order_id=#{orderId} AND dish_id=#{dishId} FOR UPDATE")
    long restored(@Param("orderId") Long orderId,@Param("dishId") Long dishId);
}
