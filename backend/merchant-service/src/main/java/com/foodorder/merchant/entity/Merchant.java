package com.foodorder.merchant.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("merchant")
@Getter
@Setter
public class Merchant {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String shopName;
    private String shopLogo;
    private String address;
    private BigDecimal longitude;
    private BigDecimal latitude;
    private String coordinateSystem;
    private String phone;
    private String description;
    private String businessLicense;
    private String rejectReason;
    private Integer status;
    private Integer isOpen;
    private BigDecimal rating;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

}
