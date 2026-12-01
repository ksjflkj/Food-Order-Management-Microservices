package com.foodorder.file.client;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.file.client.dto.*;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

@FeignClient(name="order-service",contextId="orderEvidenceClient",fallbackFactory=OrderEvidenceClientFallbackFactory.class)
public interface OrderEvidenceClient {
    @PostMapping("/internal/order/evidence/reserve")
    Result<EvidencePermitDTO> reserve(@RequestHeader(SecurityConstants.USER_ID_HEADER) Long userId,@RequestBody EvidenceUploadCommand command);
    @PostMapping("/internal/order/evidence/{id}/ready")
    Result<EvidencePermitDTO> ready(@RequestHeader(SecurityConstants.USER_ID_HEADER) Long userId,@PathVariable("id") Long id);
    @GetMapping("/internal/order/evidence/{id}/permit")
    Result<EvidencePermitDTO> permit(@RequestHeader(SecurityConstants.USER_ID_HEADER) Long userId,
            @RequestHeader(SecurityConstants.USER_ROLE_HEADER) String role,@PathVariable("id") Long id);
    @PostMapping("/internal/order/evidence/{id}/retire")
    Result<EvidencePermitDTO> retire(@RequestHeader(SecurityConstants.USER_ID_HEADER) Long userId,@PathVariable("id") Long id);
}
