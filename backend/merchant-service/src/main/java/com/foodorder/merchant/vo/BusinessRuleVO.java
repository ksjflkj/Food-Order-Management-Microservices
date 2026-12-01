package com.foodorder.merchant.vo;

import com.foodorder.merchant.dto.BusinessRuleSaveDTO;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

@Getter
@Setter
public class BusinessRuleVO {
    private Long merchantId;
    private Long version;
    private BusinessRuleSaveDTO configuration;
    private LocalDateTime createTime;
}
