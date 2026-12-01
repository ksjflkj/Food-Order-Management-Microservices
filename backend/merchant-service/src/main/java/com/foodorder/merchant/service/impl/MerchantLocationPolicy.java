package com.foodorder.merchant.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.merchant.dto.MerchantSaveDTO;
import java.math.BigDecimal;

final class MerchantLocationPolicy {
    private MerchantLocationPolicy() { }

    static boolean hasLocation(MerchantSaveDTO dto) {
        return dto.getLongitude() != null || dto.getLatitude() != null || dto.getCoordinateSystem() != null;
    }

    static void validate(MerchantSaveDTO dto) {
        if (!hasLocation(dto)) {
            return;
        }
        if (dto.isClearLocation()) {
            throw new BusinessException("清除位置时不能同时提交坐标");
        }
        if (dto.getLongitude() == null || dto.getLatitude() == null || dto.getCoordinateSystem() == null) {
            throw new BusinessException("经度、纬度和坐标系必须一起提交");
        }
        if (!"GCJ-02".equals(dto.getCoordinateSystem())) {
            throw new BusinessException("店铺坐标仅支持GCJ-02坐标系");
        }
        validateCoordinate(dto.getLongitude(), 180, "经度");
        validateCoordinate(dto.getLatitude(), 90, "纬度");
    }

    private static void validateCoordinate(BigDecimal value, int bound, String label) {
        // 服务层同样校验，避免内部调用绕过 Controller 的 Bean Validation 后发生数据库静默舍入。
        if (value.abs().compareTo(BigDecimal.valueOf(bound)) > 0 || value.stripTrailingZeros().scale() > 6) {
            throw new BusinessException(label + "范围无效或超过6位小数");
        }
    }
}
