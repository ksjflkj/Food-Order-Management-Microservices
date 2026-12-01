package com.foodorder.product.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.product.entity.DishCategory;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

@Mapper
public interface DishCategoryMapper extends BaseMapper<DishCategory> {
    int READ_QUERY_TIMEOUT_SECONDS = 2;

    @Select("""
            <script>
            SELECT id, name
            FROM dish_category
            WHERE id IN
            <foreach item='categoryId' collection='categoryIds' open='(' separator=',' close=')'>
                #{categoryId}
            </foreach>
            ORDER BY id ASC
            </script>
            """)
    @Options(timeout = READ_QUERY_TIMEOUT_SECONDS)
    List<DishCategory> selectNamesByIds(
            @Param("categoryIds") Collection<Long> categoryIds
    );

    @Select("""
            SELECT id, merchant_id, name, sort_order, create_time, update_time
            FROM dish_category
            WHERE merchant_id = #{merchantId}
            ORDER BY sort_order ASC, create_time ASC, id ASC
            """)
    @Options(timeout = READ_QUERY_TIMEOUT_SECONDS)
    List<DishCategory> selectByMerchantId(@Param("merchantId") Long merchantId);
}
