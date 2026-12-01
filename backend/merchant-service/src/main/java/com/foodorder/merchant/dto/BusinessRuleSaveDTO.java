package com.foodorder.merchant.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.List;

@Getter
@Setter
public class BusinessRuleSaveDTO {
    @NotNull @Min(0)
    private Long expectedVersion;
    @NotBlank @Size(max = 64)
    private String timezone;
    @NotEmpty @Size(max = 28)
    private List<@NotNull @Valid BusinessHoursDTO> hours;
    @NotEmpty @Size(max = 2)
    private List<@NotNull @Pattern(regexp = "DELIVERY|PICKUP") String> modes;
    @NotNull @Size(max = 100)
    private List<@NotBlank @Pattern(regexp = "[A-Z0-9][A-Z0-9_-]{0,31}") String> serviceAreaCodes;
    @NotNull @DecimalMin("0") @DecimalMax("99999.99") @Digits(integer = 5, fraction = 2)
    private BigDecimal deliveryMinimum;
    @NotNull @DecimalMin("0") @DecimalMax("99999.99") @Digits(integer = 5, fraction = 2)
    private BigDecimal pickupMinimum;
    @NotNull @DecimalMin("0") @DecimalMax("99999.99") @Digits(integer = 5, fraction = 2)
    private BigDecimal deliveryFee;
}
