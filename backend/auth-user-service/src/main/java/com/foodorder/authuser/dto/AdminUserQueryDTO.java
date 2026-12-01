package com.foodorder.authuser.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminUserQueryDTO {
    private String username;
    private String phone;
    private Integer status;
    private Long current = 1L;
    private Long size = 10L;

}
