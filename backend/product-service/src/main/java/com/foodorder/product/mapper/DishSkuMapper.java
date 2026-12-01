package com.foodorder.product.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.product.entity.DishSku;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

@Mapper
public interface DishSkuMapper extends BaseMapper<DishSku> {
    int READ_QUERY_TIMEOUT_SECONDS = 2;

    @Select("""
            <script>
            SELECT id, dish_id, sku_key, sku_name, price, original_price, packaging_fee, status
            FROM dish_sku
            WHERE dish_id IN
            <foreach item='dishId' collection='dishIds' open='(' separator=',' close=')'>
                #{dishId}
            </foreach>
            ORDER BY dish_id ASC, id ASC
            </script>
            """)
    @Options(timeout = READ_QUERY_TIMEOUT_SECONDS)
    List<DishSku> selectByDishIds(@Param("dishIds") Collection<Long> dishIds);

    @Select("""
            <script>
            SELECT id, dish_id, sku_key, sku_name, price, original_price, packaging_fee, status
            FROM dish_sku
            WHERE status = 1
              AND dish_id IN
            <foreach item='dishId' collection='dishIds' open='(' separator=',' close=')'>
                #{dishId}
            </foreach>
            ORDER BY dish_id ASC, id ASC
            </script>
            """)
    @Options(timeout = READ_QUERY_TIMEOUT_SECONDS)
    List<DishSku> selectActiveByDishIds(@Param("dishIds") Collection<Long> dishIds);
}
