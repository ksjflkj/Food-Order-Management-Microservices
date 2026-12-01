package com.foodorder.order.client;

import com.foodorder.common.result.Result;
import com.foodorder.order.client.dto.InternalDeliveryAddressDTO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "auth-user-service", contextId = "assistantAddressInternalClient")
public interface AddressInternalClient {
    @GetMapping("/internal/user/assistant/{userId}/addresses/{addressId}/delivery")
    Result<InternalDeliveryAddressDTO> deliveryAddress(
            @PathVariable("userId") Long userId,
            @PathVariable("addressId") Long addressId
    );
}
