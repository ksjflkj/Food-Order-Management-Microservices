package com.foodorder.order.dto;

import lombok.Getter;
import lombok.Setter;

/**
 * 热销菜一行。由 {@code order_item JOIN orders} 按 dish_id 分组、按销量倒序取前 N 得出。
 *
 * <p>这条查询同时消掉了原实现的致命写法：先把所有已付订单的 ID 查出来，
 * 再 {@code IN (那一整串 ID)} —— ID 列表无上界，老店铺会生成含数万个占位符的 IN 子句，
 * 撞 {@code max_allowed_packet} 或把优化器拖死，是独立于「全表进内存」的另一个故障点。
 */
@Getter
@Setter
public class OrderHotDishRowDTO {
    private Long dishId;
    private String dishName;
    private Integer salesCount = 0;

}
