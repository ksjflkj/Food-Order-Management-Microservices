package com.foodorder.product.entity;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
@Getter
@Setter
@TableName("stock_after_sale_restore")
public class StockAfterSaleRestore {
    @TableId(type=IdType.AUTO) private Long id;
    private String requestNo;
    private String afterSaleNo;
    private Long orderId;
    private Long dishId;
    private Integer quantity;
    private LocalDateTime createTime;
}
