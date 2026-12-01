package com.foodorder.marketing.mapper.projection;

import lombok.Getter;
import lombok.Setter;

/** One-row aggregate returned by the bounded merchant marketing health queries. */
@Getter
@Setter
public class MerchantMarketingHealthAggregate {
    private Long running = 0L;
    private Long scheduled = 0L;
    private Long ended = 0L;
    private Long disabled = 0L;
    private Long exhausted = 0L;
    private Long expiringSoon = 0L;
}
