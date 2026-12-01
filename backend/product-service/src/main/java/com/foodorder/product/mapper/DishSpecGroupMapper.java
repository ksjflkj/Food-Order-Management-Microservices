package com.foodorder.product.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.product.entity.DishSpecGroup;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

@Mapper
public interface DishSpecGroupMapper extends BaseMapper<DishSpecGroup> {
    int READ_QUERY_TIMEOUT_SECONDS = 2;

    @Select("""
            <script>
            SELECT id, dish_id, name, sort_order
            FROM dish_spec_group
            WHERE dish_id IN
            <foreach item='dishId' collection='dishIds' open='(' separator=',' close=')'>
                #{dishId}
            </foreach>
            ORDER BY dish_id ASC, sort_order ASC, id ASC
            </script>
            """)
    @Options(timeout = READ_QUERY_TIMEOUT_SECONDS)
    List<DishSpecGroup> selectByDishIds(@Param("dishIds") Collection<Long> dishIds);
}
