package com.foodorder.seckill.client.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class SeckillStockReservationDTO {
    private Long id;
    private String reservationNo;
    private Long activityId;
    private Long dishId;
    private Integer reservedQuantity;
    private Integer consumedQuantity;
    private Integer releasedQuantity;
    private String status;
    private Boolean unlimitedStock;

}
