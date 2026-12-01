package com.foodorder.marketing.vo;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PointExchangeOrderVO {
    private Long id;
    private Long userId;
    private Long itemId;
    private String itemName;
    private String itemType;
    private Integer pointsCost;
    private Long couponUserId;
    private String status;
    private String receiverName;
    private String receiverPhone;
    private String receiverAddress;
    private LocalDateTime createTime;

}
