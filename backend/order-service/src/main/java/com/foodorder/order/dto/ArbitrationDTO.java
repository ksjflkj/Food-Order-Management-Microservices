package com.foodorder.order.dto;

import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ArbitrationDTO {
    private boolean approve;
    @Size(max = 500, message = "仲裁说明不能超过500个字符")
    private String note;

}
