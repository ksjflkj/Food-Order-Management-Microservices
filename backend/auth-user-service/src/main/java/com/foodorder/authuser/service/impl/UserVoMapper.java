package com.foodorder.authuser.service.impl;

import com.foodorder.authuser.entity.User;
import com.foodorder.authuser.vo.UserInfoVO;
import com.foodorder.authuser.vo.UserSummaryVO;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

/**
 * User → VO 的纯同名字段映射，实现由 MapStruct 编译期生成。
 * password 不在 VO 字段中，天然不会被映射。
 */
@Mapper(unmappedTargetPolicy = ReportingPolicy.IGNORE)
interface UserVoMapper {

    UserVoMapper INSTANCE = Mappers.getMapper(UserVoMapper.class);

    UserInfoVO toUserInfoVO(User user);

    UserSummaryVO toUserSummaryVO(User user);
}
