package com.foodorder.merchant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record MerchantChatSendDTO(
        @NotBlank @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9._:-]{7,99}") String requestNo,
        @NotBlank @Size(max = 1000) String body) { }
