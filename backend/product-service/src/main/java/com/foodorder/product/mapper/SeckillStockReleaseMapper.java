package com.foodorder.product.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.product.entity.SeckillStockRelease;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SeckillStockReleaseMapper extends BaseMapper<SeckillStockRelease> {
    @Select("""
            SELECT *
            FROM seckill_stock_release
            WHERE release_no = #{releaseNo}
            """)
    SeckillStockRelease selectByReleaseNo(@Param("releaseNo") String releaseNo);

    @Select("""
            SELECT *
            FROM seckill_stock_release
            WHERE release_no = #{releaseNo}
            FOR UPDATE
            """)
    SeckillStockRelease selectByReleaseNoForUpdate(
            @Param("releaseNo") String releaseNo);
}