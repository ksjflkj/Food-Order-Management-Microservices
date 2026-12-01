package com.foodorder.marketing.mapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.marketing.entity.PointAfterSaleAdjustment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
@Mapper
public interface PointAfterSaleAdjustmentMapper extends BaseMapper<PointAfterSaleAdjustment> {
    @Select("SELECT * FROM point_after_sale_adjustment WHERE user_id=#{userId} AND remaining_debt>0 ORDER BY id LIMIT 500 FOR UPDATE")
    List<PointAfterSaleAdjustment> lockDebts(@Param("userId") Long userId);
}
