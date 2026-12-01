package com.foodorder.authuser.exception;

import com.foodorder.common.exception.BusinessException;

public class InvalidCredentialsException extends BusinessException {
    public InvalidCredentialsException() {
        super("用户名或密码错误");
    }
}
