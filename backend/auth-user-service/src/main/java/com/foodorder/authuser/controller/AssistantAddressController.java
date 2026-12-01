package com.foodorder.authuser.controller;

import com.foodorder.authuser.service.AddressService;
import com.foodorder.authuser.vo.AssistantAddressVO;
import com.foodorder.authuser.vo.InternalDeliveryAddressVO;
import com.foodorder.common.result.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/internal/user/assistant")
public class AssistantAddressController {
    private final AddressService addressService;

    public AssistantAddressController(AddressService addressService) {
        this.addressService = addressService;
    }

    @GetMapping("/{userId}/addresses")
    public Result<List<AssistantAddressVO>> addresses(@PathVariable Long userId) {
        List<AssistantAddressVO> addresses = addressService.listMyAddresses(userId, 10).stream()
                .map(AssistantAddressVO::from)
                .toList();
        return Result.success(addresses);
    }

    @GetMapping("/{userId}/addresses/{addressId}/delivery")
    public Result<InternalDeliveryAddressVO> deliveryAddress(
            @PathVariable Long userId,
            @PathVariable Long addressId
    ) {
        return Result.success(InternalDeliveryAddressVO.from(
                addressService.getOwnedAddress(userId, addressId)
        ));
    }
}
