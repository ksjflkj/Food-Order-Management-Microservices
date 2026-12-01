package com.foodorder.aichat.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ActionConfirmDTO {
    @NotBlank
    @Size(max = 128)
    private String confirmationToken;

    @Size(max = 100)
    private String clientRequestId;

}
