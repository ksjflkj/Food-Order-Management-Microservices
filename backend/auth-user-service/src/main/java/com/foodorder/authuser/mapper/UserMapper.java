package com.foodorder.authuser.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.foodorder.authuser.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Collection;
import java.util.List;

@Mapper
public interface UserMapper extends BaseMapper<User> {
    int SUMMARY_QUERY_TIMEOUT_SECONDS = 2;

    @Update("""
            UPDATE `user` SET status = #{status}
            WHERE id = #{id} AND status = #{expectedStatus}
              AND role = #{expectedRole} AND role != 'ADMIN'
            """)
    int updateStatusIfUnchanged(@Param("id") Long id, @Param("status") Integer status,
                                @Param("expectedStatus") Integer expectedStatus,
                                @Param("expectedRole") String expectedRole);

    @Select("""
            <script>
            SELECT id, username, nickname, avatar
            FROM `user`
            WHERE id IN
            <foreach item='userId' collection='userIds' open='(' separator=',' close=')'>
                #{userId}
            </foreach>
            ORDER BY id ASC
            </script>
            """)
    @Options(timeout = SUMMARY_QUERY_TIMEOUT_SECONDS)
    List<User> selectSummariesByIds(@Param("userIds") Collection<Long> userIds);
}
