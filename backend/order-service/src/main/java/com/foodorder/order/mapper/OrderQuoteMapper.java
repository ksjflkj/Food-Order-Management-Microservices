package com.foodorder.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.order.entity.OrderQuote;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface OrderQuoteMapper extends BaseMapper<OrderQuote> {
    @Select("SELECT * FROM order_quote WHERE quote_no = #{quoteNo} AND user_id = #{userId}")
    @Options(timeout = 2)
    OrderQuote selectOwned(@Param("quoteNo") String quoteNo, @Param("userId") Long userId);

    @Select("SELECT * FROM order_quote WHERE quote_no = #{quoteNo} AND user_id = #{userId} FOR UPDATE")
    @Options(timeout = 2)
    OrderQuote selectOwnedForUpdate(@Param("quoteNo") String quoteNo, @Param("userId") Long userId);

    @Select("""
            SELECT q.* FROM order_quote q WHERE q.expires_at <= #{now}
                AND NOT EXISTS (SELECT 1 FROM orders o WHERE o.quote_no = q.quote_no)
            ORDER BY q.expires_at, q.quote_no LIMIT #{limit} FOR UPDATE SKIP LOCKED
            """)
    @Options(timeout = 2)
    List<OrderQuote> lockExpired(@Param("now") LocalDateTime now, @Param("limit") int limit);
}
