package com.foodorder.product.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@TableName("dish_spec_option")
@Getter
@Setter
public class DishSpecOption {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long groupId;
    private Long dishId;
    private String name;
    private Integer sortOrder;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

}
