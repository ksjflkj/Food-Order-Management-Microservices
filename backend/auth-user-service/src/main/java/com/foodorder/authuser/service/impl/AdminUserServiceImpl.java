package com.foodorder.authuser.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.authuser.dto.AdminUserQueryDTO;
import com.foodorder.authuser.entity.User;
import com.foodorder.authuser.mapper.UserMapper;
import com.foodorder.authuser.service.AdminUserService;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.web.PageSupport;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
public class AdminUserServiceImpl implements AdminUserService {
    private static final String ROLE_ADMIN = "ADMIN";

    private final UserMapper userMapper;
    private final TokenVersionServiceImpl tokenVersionService;

    public AdminUserServiceImpl(UserMapper userMapper, TokenVersionServiceImpl tokenVersionService) {
        this.userMapper = userMapper;
        this.tokenVersionService = tokenVersionService;
    }

    @Override
    public Page<User> pageUsers(AdminUserQueryDTO queryDTO) {
        Page<User> page = new Page<>(PageSupport.current(queryDTO.getCurrent()), PageSupport.size(queryDTO.getSize()));
        LambdaQueryWrapper<User> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(queryDTO.getUsername())) {
            wrapper.like(User::getUsername, queryDTO.getUsername());
        }
        if (StringUtils.hasText(queryDTO.getPhone())) {
            wrapper.like(User::getPhone, queryDTO.getPhone());
        }
        if (queryDTO.getStatus() != null) {
            wrapper.eq(User::getStatus, queryDTO.getStatus());
        }
        wrapper.ne(User::getRole, ROLE_ADMIN)
                .orderByDesc(User::getCreateTime);

        Page<User> result = userMapper.selectPage(page, wrapper);
        result.getRecords().forEach(user -> user.setPassword(null));
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateUserStatus(Long id, Integer status) {
        if (status == null || (status != 0 && status != 1)) {
            throw new BusinessException("状态值非法");
        }

        User user = userMapper.selectById(id);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        if (ROLE_ADMIN.equals(user.getRole())) {
            throw new BusinessException("不能操作管理员账号");
        }

        if (status.equals(user.getStatus())) {
            return;
        }
        // 只更新状态；读取后发生角色或状态变化时拒绝旧快照，避免覆盖并发改密/授权。
        int updated = userMapper.updateStatusIfUnchanged(id, status, user.getStatus(), user.getRole());
        if (updated != 1) {
            throw new BusinessException("用户状态或角色已变化，请刷新后重试");
        }
        // 禁用和恢复都使旧 JWT 失效，避免状态变更后继续复用旧身份。
        tokenVersionService.bumpVersion(id);
    }
}
