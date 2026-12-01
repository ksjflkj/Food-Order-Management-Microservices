package com.foodorder.order.vo;

public record AfterSaleActionVO(
        Long afterSaleId,
        String afterSaleNo,
        String status,
        Long rowVersion,
        Long accountVersion,
        Long handlingVersion) {
    public AfterSaleActionVO(
            Long afterSaleId,
            String afterSaleNo,
            String status,
            Long rowVersion,
            Long accountVersion) {
        this(afterSaleId, afterSaleNo, status, rowVersion, accountVersion, null);
    }
}
