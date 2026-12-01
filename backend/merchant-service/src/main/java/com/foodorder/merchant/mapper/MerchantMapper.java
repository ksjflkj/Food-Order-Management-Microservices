package com.foodorder.merchant.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.merchant.entity.Merchant;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

@Mapper
public interface MerchantMapper extends BaseMapper<Merchant> {
    int DASHBOARD_QUERY_TIMEOUT_SECONDS = 2;
    int ADMIN_ASSISTANT_QUERY_TIMEOUT_SECONDS = 2;
    int SUMMARY_QUERY_TIMEOUT_SECONDS = 2;
    int OWNER_QUERY_TIMEOUT_SECONDS = 2;

    @Select("SELECT id FROM merchant "
            + "WHERE user_id = #{userId} AND status = 1 AND id > #{afterId} "
            + "ORDER BY id ASC LIMIT #{limit}")
    @Options(timeout = OWNER_QUERY_TIMEOUT_SECONDS)
    List<Long> selectActiveIdsByOwnerPage(@Param("userId") Long userId,
                                          @Param("afterId") Long afterId,
                                          @Param("limit") Integer limit);

    @Select("SELECT id, user_id, shop_name, shop_logo, is_open FROM merchant "
            + "WHERE user_id = #{userId} AND status = 1 AND id > #{afterId} "
            + "ORDER BY id ASC LIMIT #{limit}")
    @Options(timeout = OWNER_QUERY_TIMEOUT_SECONDS)
    List<Merchant> selectActiveOwnerMerchantsPage(@Param("userId") Long userId,
                                                   @Param("afterId") Long afterId,
                                                   @Param("limit") Integer limit);

    @Select("SELECT id, shop_name, status, is_open, rating, update_time FROM merchant "
            + "WHERE user_id = #{userId} AND id > #{afterId} "
            + "ORDER BY id ASC LIMIT #{limit}")
    @Options(timeout = OWNER_QUERY_TIMEOUT_SECONDS)
    List<Merchant> selectOwnedAssistantStoresPage(@Param("userId") Long userId,
                                                   @Param("afterId") Long afterId,
                                                   @Param("limit") Integer limit);

    @Select("""
            <script>
            SELECT id, user_id, shop_name, shop_logo
            FROM merchant
            WHERE id IN
            <foreach item='merchantId' collection='merchantIds' open='(' separator=',' close=')'>
                #{merchantId}
            </foreach>
            ORDER BY id ASC
            </script>
            """)
    @Options(timeout = SUMMARY_QUERY_TIMEOUT_SECONDS)
    List<Merchant> selectSummariesByIds(
            @Param("merchantIds") Collection<Long> merchantIds
    );

    @Select("""
            <script>
            SELECT id, shop_name
            FROM merchant
            WHERE status = 1 AND is_open = 1 AND id IN
            <foreach item='id' collection='ids' open='(' separator=',' close=')'>#{id}</foreach>
            ORDER BY id ASC
            LIMIT 100
            </script>
            """)
    @Options(timeout = SUMMARY_QUERY_TIMEOUT_SECONDS)
    List<Merchant> selectOpenRankingMerchants(@Param("ids") Collection<Long> ids);

    @Select("SELECT COUNT(*) FROM merchant")
    @Options(timeout = DASHBOARD_QUERY_TIMEOUT_SECONDS)
    Long selectDashboardMerchantCount();

    @Select("SELECT COUNT(*) FROM merchant WHERE status = #{status}")
    @Options(timeout = DASHBOARD_QUERY_TIMEOUT_SECONDS)
    Long selectDashboardMerchantCountByStatus(@Param("status") Integer status);

    @Select("SELECT COUNT(*) FROM merchant WHERE status = 0")
    @Options(timeout = ADMIN_ASSISTANT_QUERY_TIMEOUT_SECONDS)
    Long countPendingReview();

    @Select("SELECT id, shop_name, status, create_time FROM merchant "
            + "WHERE status = 0 ORDER BY create_time ASC, id ASC LIMIT #{limit}")
    @Options(timeout = ADMIN_ASSISTANT_QUERY_TIMEOUT_SECONDS)
    List<Merchant> selectAdminAssistantPendingReviewQueue(@Param("limit") int limit);

    /**
     * 只更新评分列，返回影响行数。
     *
     * <p>不能用 {@code updateById} 回写整行：评分由 review-service 在用户评价后异步刷新，
     * 「读取整行 → 改 rating → 写回整行」会把读取时的旧值一并写回，
     * 覆盖这期间管理员/商家对营业状态、店名等字段的修改（典型表现是刚下架的店又变回营业中）。
     */
    @Update("UPDATE merchant SET rating = #{rating}, update_time = NOW() WHERE id = #{merchantId}")
    int updateRatingById(@Param("merchantId") Long merchantId, @Param("rating") BigDecimal rating);
}
