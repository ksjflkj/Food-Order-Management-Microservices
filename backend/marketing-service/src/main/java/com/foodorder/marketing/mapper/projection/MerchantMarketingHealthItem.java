package com.foodorder.marketing.mapper.projection;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** Bounded detail row used to build the existing merchant health response. */
@Getter
@Setter
public class MerchantMarketingHealthItem {
    private Long id;
    private Long merchantId;
    private String name;
    private String status;
    private Integer remainCount;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
}
