package com.foodorder.authuser.controller;

import com.foodorder.authuser.dto.AddressSaveDTO;
import com.foodorder.authuser.entity.Address;
import com.foodorder.authuser.service.AddressService;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static com.foodorder.common.security.RequestIdentity.requireUserId;

@RestController
@RequestMapping("/api/address")
public class AddressController {
    private final AddressService addressService;

    public AddressController(AddressService addressService) {
        this.addressService = addressService;
    }

    @PostMapping("/save")
    public Result<String> save(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @Valid @RequestBody AddressSaveDTO dto
    ) {
        addressService.saveAddress(requireUserId(userId), dto);
        return Result.successMessage("保存成功");
    }

    @GetMapping("/my")
    public Result<List<Address>> my(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId
    ) {
        return Result.success(addressService.listMyAddresses(requireUserId(userId)));
    }

    @DeleteMapping("/{id}")
    public Result<String> delete(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id
    ) {
        addressService.deleteAddress(requireUserId(userId), id);
        return Result.successMessage("删除成功");
    }

}
