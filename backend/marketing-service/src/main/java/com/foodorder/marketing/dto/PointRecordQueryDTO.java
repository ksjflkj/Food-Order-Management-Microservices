package com.foodorder.marketing.dto;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class PointRecordQueryDTO {
    private String changeType;
    private Long current = 1L;
    private Long size = 10L;

}
