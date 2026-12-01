package com.foodorder.authuser.service.impl;

import com.foodorder.authuser.config.AddressLimitProperties;
import com.foodorder.authuser.dto.AddressSaveDTO;
import com.foodorder.authuser.entity.Address;
import com.foodorder.authuser.mapper.AddressMapper;
import com.foodorder.authuser.service.AddressService;
import com.foodorder.common.exception.BusinessException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class AddressServiceImpl implements AddressService {
    private final AddressMapper addressMapper;
    private final AddressLimitProperties addressLimitProperties;

    @Autowired
    public AddressServiceImpl(
            AddressMapper addressMapper,
            AddressLimitProperties addressLimitProperties
    ) {
        this.addressMapper = addressMapper;
        this.addressLimitProperties = addressLimitProperties;
    }

    /**
     * Keeps direct construction in legacy unit tests source-compatible; the
     * application path always uses the validated configuration bean above.
     */
    public AddressServiceImpl(AddressMapper addressMapper) {
        this(addressMapper, new AddressLimitProperties(100));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveAddress(Long userId, AddressSaveDTO dto) {
        Address address = toAddress(userId, dto);
        if (dto.getId() == null) {
            addressMapper.lockUserForAddressCreate(userId);
            if (addressMapper.countByUserId(userId) >= addressLimitProperties.maxPerUser()) {
                throw new BusinessException(
                        "每个用户最多保存" + addressLimitProperties.maxPerUser() + "个收货地址");
            }
            if (Boolean.TRUE.equals(isDefault(dto))) {
                addressMapper.clearDefaultByUserId(userId);
            }
            addressMapper.insert(address);
            return;
        }

        Address existing = addressMapper.selectById(dto.getId());
        if (existing == null || !userId.equals(existing.getUserId())) {
            throw new BusinessException("无权修改该地址");
        }
        if (Boolean.TRUE.equals(isDefault(dto))) {
            addressMapper.clearDefaultByUserId(userId);
        }
        addressMapper.updateById(address);
    }

    @Override
    public List<Address> listMyAddresses(Long userId) {
        return listMyAddresses(userId, addressLimitProperties.maxPerUser());
    }

    @Override
    public List<Address> listMyAddresses(Long userId, int limit) {
        if (limit < 1 || limit > addressLimitProperties.maxPerUser()) {
            throw new IllegalArgumentException("address limit must be between 1 and configured maximum");
        }
        return addressMapper.selectBoundedByUserId(
                userId, limit);
    }

    @Override
    public Address getOwnedAddress(Long userId, Long addressId) {
        Address address = addressMapper.selectOwnedById(userId, addressId);
        if (address == null) {
            throw new BusinessException("地址不存在或无权使用");
        }
        return address;
    }

    @Override
    public void deleteAddress(Long userId, Long id) {
        Address existing = addressMapper.selectById(id);
        if (existing == null || !userId.equals(existing.getUserId())) {
            throw new BusinessException("无权删除该地址");
        }
        addressMapper.deleteById(id);
    }

    private static Address toAddress(Long userId, AddressSaveDTO dto) {
        Address address = new Address();
        address.setId(dto.getId());
        address.setUserId(userId);
        address.setContactName(dto.getContactName());
        address.setContactPhone(dto.getContactPhone());
        address.setProvince(dto.getProvince());
        address.setCity(dto.getCity());
        address.setDistrict(dto.getDistrict());
        // 旧客户端省略此字段时沿用 NOT_NULL 更新策略，保留已补录的区域；显式空串表示清除。
        address.setServiceAreaCode(dto.getServiceAreaCode());
        address.setDetailAddress(dto.getDetailAddress());
        address.setIsDefault(Boolean.TRUE.equals(isDefault(dto)) ? 1 : 0);
        return address;
    }

    private static Boolean isDefault(AddressSaveDTO dto) {
        return dto.getIsDefault() != null && dto.getIsDefault() == 1;
    }
}
