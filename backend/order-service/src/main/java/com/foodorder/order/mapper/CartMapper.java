package com.foodorder.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.order.entity.Cart;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface CartMapper extends BaseMapper<Cart> {
    int MAX_ITEMS_PER_USER = 100;
    int CART_QUERY_TIMEOUT_SECONDS = 2;

    /**
     * Read a user's cart with a database-enforced upper bound.
     *
     * <p>The cart is user-owned, so callers must not use an unbounded
     * {@code selectList} here: a large cart would otherwise expand both the
     * result set and every downstream product lookup before Java can trim it.
     */
    @Select("""
            <script>
            SELECT id, user_id, merchant_id, dish_id, sku_id, quantity,
                   dish_tags, spec_key, create_time, update_time
            FROM cart
            WHERE user_id = #{userId}
            ORDER BY create_time DESC, id DESC
            LIMIT #{limit}
            </script>
            """)
    @Options(timeout = CART_QUERY_TIMEOUT_SECONDS)
    List<Cart> selectByUserIdLimited(
            @Param("userId") Long userId,
            @Param("limit") int limit
    );

    /**
     * Order creation needs the oldest-first view and one extra row so it can
     * reject an over-limit legacy cart instead of silently ordering a prefix.
     */
    @Select("""
            <script>
            SELECT id, user_id, merchant_id, dish_id, sku_id, quantity,
                   dish_tags, spec_key, create_time, update_time
            FROM cart
            WHERE user_id = #{userId}
            ORDER BY create_time ASC, id ASC
            LIMIT #{limit}
            </script>
            """)
    @Options(timeout = CART_QUERY_TIMEOUT_SECONDS)
    List<Cart> selectByUserIdForOrder(
            @Param("userId") Long userId,
            @Param("limit") int limit
    );

    @Select("""
            SELECT id, user_id, merchant_id, dish_id, sku_id, quantity, dish_tags, spec_key, create_time, update_time
            FROM cart WHERE user_id = #{userId} ORDER BY create_time ASC, id ASC LIMIT #{limit} FOR UPDATE
            """)
    @Options(timeout = CART_QUERY_TIMEOUT_SECONDS)
    List<Cart> selectByUserIdForOrderForUpdate(@Param("userId") Long userId, @Param("limit") int limit);

    @Delete("""
            DELETE FROM cart WHERE id = #{cart.id} AND user_id = #{cart.userId}
                AND merchant_id = #{cart.merchantId} AND dish_id = #{cart.dishId}
                AND sku_id <=> #{cart.skuId} AND quantity = #{cart.quantity}
                AND spec_key <=> #{cart.specKey} AND dish_tags <=> #{cart.dishTags}
            """)
    @Options(timeout = CART_QUERY_TIMEOUT_SECONDS)
    int deleteQuotedItemIfUnchanged(@Param("cart") Cart cart);

    @Select("SELECT 1 FROM cart "
            + "WHERE user_id = #{userId} AND merchant_id <> #{merchantId} LIMIT 1")
    @Options(timeout = CART_QUERY_TIMEOUT_SECONDS)
    Integer existsOtherMerchantCart(
            @Param("userId") Long userId,
            @Param("merchantId") Long merchantId
    );

    /**
     * Materialize the stable per-user mutex used by new cart-item admission.
     * INSERT IGNORE is intentional: a concurrent first writer waits for the
     * unique-key decision, then the following FOR UPDATE takes the row lock.
     */
    @Insert("INSERT IGNORE INTO cart_capacity_lock (user_id) VALUES (#{userId})")
    @Options(timeout = CART_QUERY_TIMEOUT_SECONDS)
    int ensureCapacityLockRow(@Param("userId") Long userId);

    /**
     * Serialize the capacity recheck and insert across all order-service
     * instances. The caller must execute this statement in a transaction.
     */
    @Select("SELECT user_id FROM cart_capacity_lock WHERE user_id = #{userId} FOR UPDATE")
    @Options(timeout = CART_QUERY_TIMEOUT_SECONDS)
    Long lockCapacityRowForUpdate(@Param("userId") Long userId);

    @Update("""
            UPDATE cart
            SET quantity = #{targetQuantity}, update_time = NOW()
            WHERE id = #{cartItemId}
              AND user_id = #{userId}
              AND quantity = #{expectedQuantity}
            """)
    int updateQuantityIfExpected(
            @Param("cartItemId") Long cartItemId,
            @Param("userId") Long userId,
            @Param("expectedQuantity") Integer expectedQuantity,
            @Param("targetQuantity") Integer targetQuantity
    );

    @Delete("""
            DELETE FROM cart
            WHERE id = #{cartItemId}
              AND user_id = #{userId}
              AND quantity = #{expectedQuantity}
            """)
    int deleteIfExpected(
            @Param("cartItemId") Long cartItemId,
            @Param("userId") Long userId,
            @Param("expectedQuantity") Integer expectedQuantity
    );
}
