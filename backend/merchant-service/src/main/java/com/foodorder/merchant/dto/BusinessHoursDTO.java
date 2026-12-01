package com.foodorder.merchant.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class BusinessHoursDTO {
    @NotNull @Min(1) @Max(7)
    private Integer dayOfWeek;
    @NotNull @Pattern(regexp = "(?:[01][0-9]|2[0-3]):[0-5][0-9]")
    private String start;
    @NotNull @Pattern(regexp = "(?:[01][0-9]|2[0-3]):[0-5][0-9]|24:00")
    private String end;
}
