package com.foodorder.seckill.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

public record SeckillDlqReplayRequest(
        @NotBlank @Size(max = 100) String ticketNo,
        @NotBlank @Size(max = 500) String reason,
        @NotEmpty @Size(max = 100) @Valid List<@NotNull @Positive Long> messageIds) {
}
