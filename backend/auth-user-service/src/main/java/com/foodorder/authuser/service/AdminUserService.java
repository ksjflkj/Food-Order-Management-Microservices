package com.foodorder.authuser.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.authuser.dto.AdminUserQueryDTO;
import com.foodorder.authuser.entity.User;

public interface AdminUserService {
    Page<User> pageUsers(AdminUserQueryDTO queryDTO);

    void updateUserStatus(Long id, Integer status);
}
