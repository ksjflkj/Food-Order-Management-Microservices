package com.foodorder.authuser.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.authuser.entity.Address;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface AddressMapper extends BaseMapper<Address> {
    int READ_QUERY_TIMEOUT_SECONDS = 2;

    @Select("""
            SELECT id, user_id, contact_name, contact_phone, province, city, district,
                   service_area_code, detail_address, is_default, create_time, update_time
            FROM address
            WHERE user_id = #{userId}
            ORDER BY is_default DESC, update_time DESC, id DESC
            LIMIT #{limit}
            """)
    @Options(timeout = READ_QUERY_TIMEOUT_SECONDS)
    List<Address> selectBoundedByUserId(
            @Param("userId") Long userId,
            @Param("limit") int limit
    );

    @Select("""
            SELECT id, user_id, contact_name, contact_phone, province, city, district,
                   service_area_code, detail_address, is_default, create_time, update_time
            FROM address
            WHERE id = #{addressId}
              AND user_id = #{userId}
            LIMIT 1
            """)
    @Options(timeout = READ_QUERY_TIMEOUT_SECONDS)
    Address selectOwnedById(
            @Param("userId") Long userId,
            @Param("addressId") Long addressId
    );

    @Select("SELECT COUNT(*) FROM address WHERE user_id = #{userId}")
    @Options(timeout = READ_QUERY_TIMEOUT_SECONDS)
    long countByUserId(@Param("userId") Long userId);

    /**
     * Lock the owning user row before a create-side count, so concurrent
     * requests on different service instances cannot both pass the quota.
     */
    @Select("SELECT id FROM `user` WHERE id = #{userId} FOR UPDATE")
    @Options(timeout = READ_QUERY_TIMEOUT_SECONDS)
    Long lockUserForAddressCreate(@Param("userId") Long userId);

    @Update("UPDATE address SET is_default = 0 WHERE user_id = #{userId}")
    int clearDefaultByUserId(@Param("userId") Long userId);
}
