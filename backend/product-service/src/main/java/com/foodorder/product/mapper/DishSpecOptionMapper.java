package com.foodorder.product.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.product.entity.DishSpecOption;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

@Mapper
public interface DishSpecOptionMapper extends BaseMapper<DishSpecOption> {
    int READ_QUERY_TIMEOUT_SECONDS = 2;

    @Select("""
            <script>
            SELECT id, group_id, dish_id, name, sort_order
            FROM dish_spec_option
            WHERE dish_id IN
            <foreach item='dishId' collection='dishIds' open='(' separator=',' close=')'>
                #{dishId}
            </foreach>
            ORDER BY dish_id ASC, group_id ASC, sort_order ASC, id ASC
            </script>
            """)
    @Options(timeout = READ_QUERY_TIMEOUT_SECONDS)
    List<DishSpecOption> selectByDishIds(@Param("dishIds") Collection<Long> dishIds);
}
