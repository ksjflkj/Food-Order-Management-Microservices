package com.foodorder.product.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.product.dto.MerchantCatalogHealthAggregateDTO;
import com.foodorder.product.entity.Dish;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Collection;
import java.util.List;

@Mapper
public interface DishMapper extends BaseMapper<Dish> {
    int HEALTH_QUERY_TIMEOUT_SECONDS = 2;
    int INTERNAL_SNAPSHOT_QUERY_TIMEOUT_SECONDS = 2;
    int USER_MENU_QUERY_TIMEOUT_SECONDS = 2;

    @Select("""
            SELECT id, merchant_id, category_id, name, image, price, original_price, packaging_fee, price_version,
                   description, status, sales, stock, create_time, update_time
            FROM dish
            WHERE merchant_id = #{merchantId}
              AND status = 1
            ORDER BY create_time DESC, id DESC
            LIMIT #{limit}
            """)
    @Options(timeout = USER_MENU_QUERY_TIMEOUT_SECONDS)
    List<Dish> selectUserMenuDishes(
            @Param("merchantId") Long merchantId,
            @Param("limit") int limit
    );

    @Select("""
            <script>
            SELECT id, merchant_id, name, image, price, packaging_fee, price_version, status, stock
            FROM dish
            WHERE id IN
            <foreach item='dishId' collection='dishIds' open='(' separator=',' close=')'>
                #{dishId}
            </foreach>
            ORDER BY id ASC
            </script>
            """)
    @Options(timeout = INTERNAL_SNAPSHOT_QUERY_TIMEOUT_SECONDS)
    List<Dish> selectInternalSnapshotsByIds(
            @Param("dishIds") Collection<Long> dishIds
    );

    @Select("""
            <script>
            SELECT COUNT(*) AS total,
                   COALESCE(SUM(CASE WHEN status = 1 THEN 1 ELSE 0 END), 0) AS onSale,
                   COALESCE(SUM(CASE WHEN status &lt;&gt; 1 OR status IS NULL THEN 1 ELSE 0 END), 0) AS offSale,
                   COALESCE(SUM(CASE WHEN status = 1 AND stock = 0 THEN 1 ELSE 0 END), 0) AS outOfStock,
                   COALESCE(SUM(CASE WHEN status = 1
                                      AND stock IS NOT NULL AND stock &lt;&gt; -1
                                      AND stock &gt; 0 AND stock &lt;= 10
                                     THEN 1 ELSE 0 END), 0) AS lowStock,
                   COALESCE(SUM(CASE WHEN image IS NULL OR TRIM(image) = '' THEN 1 ELSE 0 END), 0)
                       AS missingImage,
                   COALESCE(SUM(CASE WHEN category_id IS NULL OR category_id &lt;= 0 THEN 1 ELSE 0 END), 0)
                       AS uncategorized
            FROM dish
            WHERE merchant_id IN
            <foreach item='merchantId' collection='merchantIds' open='(' separator=',' close=')'>
                #{merchantId}
            </foreach>
            </script>
            """)
    @Options(timeout = HEALTH_QUERY_TIMEOUT_SECONDS)
    MerchantCatalogHealthAggregateDTO aggregateMerchantCatalogHealth(
            @Param("merchantIds") Collection<Long> merchantIds
    );

    @Select("""
            <script>
            SELECT id, merchant_id, name, status, stock, category_id, image
            FROM dish
            WHERE merchant_id IN
            <foreach item='merchantId' collection='merchantIds' open='(' separator=',' close=')'>
                #{merchantId}
            </foreach>
            <choose>
                <when test='issue == "OUT_OF_STOCK"'>
                    AND status = 1 AND stock = 0
                </when>
                <when test='issue == "LOW_STOCK"'>
                    AND status = 1 AND stock IS NOT NULL AND stock &lt;&gt; -1
                    AND stock &gt; 0 AND stock &lt;= 10
                </when>
                <when test='issue == "MISSING_IMAGE"'>
                    AND (image IS NULL OR TRIM(image) = '')
                </when>
                <when test='issue == "UNCATEGORIZED"'>
                    AND (category_id IS NULL OR category_id &lt;= 0)
                </when>
                <when test='issue == "OFF_SALE"'>
                    AND (status &lt;&gt; 1 OR status IS NULL)
                </when>
                <otherwise>
                    AND (
                        (status = 1 AND stock = 0)
                        OR (status = 1 AND stock IS NOT NULL AND stock &lt;&gt; -1
                            AND stock &gt; 0 AND stock &lt;= 10)
                        OR image IS NULL OR TRIM(image) = ''
                        OR category_id IS NULL OR category_id &lt;= 0
                        OR status &lt;&gt; 1 OR status IS NULL
                    )
                </otherwise>
            </choose>
            ORDER BY CASE
                WHEN status = 1 AND stock = 0 THEN 0
                WHEN image IS NULL OR TRIM(image) = ''
                     OR category_id IS NULL OR category_id &lt;= 0 THEN 1
                WHEN status = 1 AND stock IS NOT NULL AND stock &lt;&gt; -1
                     AND stock &gt; 0 AND stock &lt;= 10 THEN 2
                ELSE 3
            END,
            id ASC
            LIMIT #{limit}
            </script>
            """)
    @Options(timeout = HEALTH_QUERY_TIMEOUT_SECONDS)
    List<Dish> selectMerchantCatalogHealthIssues(
            @Param("merchantIds") Collection<Long> merchantIds,
            @Param("issue") String issue,
            @Param("limit") int limit
    );

    @Select("SELECT id FROM dish WHERE id = #{dishId} FOR UPDATE")
    Long lockById(@Param("dishId") Long dishId);

    @Update("""
            UPDATE dish
            SET stock = stock - #{quantity},
                sales = COALESCE(sales, 0) + #{quantity}
            WHERE id = #{dishId}
              AND status = 1
              AND stock >= #{quantity}
            """)
    int deductStockIfEnough(@Param("dishId") Long dishId, @Param("quantity") Integer quantity);

    @Update("""
            UPDATE dish
            SET stock = stock + #{quantity},
                sales = GREATEST(COALESCE(sales, 0) - #{quantity}, 0)
            WHERE id = #{dishId}
            """)
    int restoreStockById(@Param("dishId") Long dishId, @Param("quantity") Integer quantity);

    @Update("""
            UPDATE dish
            SET stock = CASE
                    WHEN stock < 0 THEN stock
                    ELSE stock - #{quantity}
                END,
                update_time = NOW()
            WHERE id = #{dishId}
              AND (stock < 0 OR stock >= #{quantity})
            """)
    int reserveStockIfEnough(
            @Param("dishId") Long dishId,
            @Param("quantity") Integer quantity);

    @Update("""
            UPDATE dish
            SET stock = CASE
                    WHEN stock < 0 THEN stock
                    ELSE stock + #{quantity}
                END
            WHERE id = #{dishId}
            """)
    int releaseReservedStock(
            @Param("dishId") Long dishId,
            @Param("quantity") Integer quantity);

    @Update("""
            UPDATE dish
            SET sales = COALESCE(sales, 0) + #{quantity}
            WHERE id = #{dishId}
            """)
    int increaseReservedSales(
            @Param("dishId") Long dishId,
            @Param("quantity") Integer quantity);

    @Update("""
            UPDATE dish
            SET sales = GREATEST(COALESCE(sales, 0) - #{quantity}, 0)
            WHERE id = #{dishId}
            """)
    int decreaseReservedSales(
            @Param("dishId") Long dishId,
            @Param("quantity") Integer quantity);

    /**
     * 商家手工调整库存：以增量方式原子加减，只动 stock 不动 sales。
     * 用于替代「读取整行→回写 stock」——后者会把并发订单已扣减的库存"复活"造成超卖。
     *
     * <p>带 {@code stock + delta >= 0} 栅栏而非 GREATEST 兜底：调减超过现有余量时应当
     * 影响 0 行、让调用方报错，而不是静默夹到 0（后者会把"卖超了"伪装成调整成功）。
     */
    @Update("""
            UPDATE dish
            SET stock = COALESCE(stock, 0) + #{delta}
            WHERE id = #{dishId}
              AND COALESCE(stock, 0) + #{delta} >= 0
            """)
    int adjustStockByDelta(@Param("dishId") Long dishId, @Param("delta") Integer delta);
}
