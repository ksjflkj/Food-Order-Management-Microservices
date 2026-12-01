package com.foodorder.authuser.service;

import com.foodorder.authuser.dto.AddressSaveDTO;
import com.foodorder.authuser.entity.Address;

import java.util.List;

public interface AddressService {
    void saveAddress(Long userId, AddressSaveDTO dto);

    List<Address> listMyAddresses(Long userId);

    List<Address> listMyAddresses(Long userId, int limit);

    Address getOwnedAddress(Long userId, Long addressId);

    void deleteAddress(Long userId, Long id);
}
