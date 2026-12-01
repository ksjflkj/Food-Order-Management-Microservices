package com.foodorder.order.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.order.entity.OrderItemAllocation;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/** 沿原逐件快照选取下一段可退单元，不按申请次数重新分摊优惠尾差。 */
final class AfterSaleAllocationCalculator {
    private static final ObjectMapper JSON = new ObjectMapper();

    Plan calculate(
            List<LineRequest> lines,
            BigDecimal packagingRequested,
            BigDecimal deliveryRequested,
            BigDecimal packagingRemaining,
            BigDecimal deliveryRemaining) {
        if (lines == null || lines.size() > 100) throw new BusinessException("售后商品明细不合法");
        long packaging = cents(packagingRequested);
        long delivery = cents(deliveryRequested);
        if (packaging > cents(packagingRemaining) || delivery > cents(deliveryRemaining)) {
            throw new BusinessException("费用退款超过剩余可退额度");
        }
        List<LinePlan> selected = new ArrayList<>();
        long goods = 0;
        long subsidy = 0;
        java.util.Set<Long> seen = new java.util.HashSet<>();
        for (LineRequest line : lines) {
            if (line == null
                    || line.allocation() == null
                    || line.allocation().getOrderItemId() == null
                    || !seen.add(line.allocation().getOrderItemId())
                    || line.quantity() < 1
                    || line.originalQuantity() < 1
                    || line.refundedQuantity() < 0
                    || line.quantity() > line.originalQuantity() - line.refundedQuantity()) {
                throw new BusinessException("售后商品数量超过剩余可退数量");
            }
            List<OrderPricingCalculator.UnitAllocation> units =
                    units(line.allocation(), line.originalQuantity());
            int first = line.refundedQuantity() + 1;
            int last = first + line.quantity() - 1;
            long payable = 0;
            long platform = 0;
            long merchant = 0;
            for (var group : units) {
                int overlap =
                        Math.max(
                                0,
                                Math.min(last, group.firstUnitNo() + group.quantity() - 1)
                                        - Math.max(first, group.firstUnitNo())
                                        + 1);
                payable = add(payable, multiply(cents(group.payableAmount()), overlap));
                platform = add(platform, multiply(cents(group.platformDiscount()), overlap));
                merchant = add(merchant, multiply(cents(group.merchantDiscount()), overlap));
            }
            selected.add(
                    new LinePlan(
                            line.allocation().getOrderItemId(),
                            first,
                            line.quantity(),
                            money(payable),
                            money(platform),
                            money(merchant)));
            goods = add(goods, payable);
            subsidy = add(subsidy, platform);
        }
        if (selected.isEmpty() && packaging == 0 && delivery == 0)
            throw new BusinessException("请选择售后商品或费用");
        long user = add(add(goods, packaging), delivery);
        // C 固定零佣金且平台补贴补给商家，因此商家减少额还包含所选单元的平台补贴。
        return new Plan(
                List.copyOf(selected),
                money(goods),
                money(packaging),
                money(delivery),
                money(subsidy),
                money(user),
                money(add(user, subsidy)));
    }

    private List<OrderPricingCalculator.UnitAllocation> units(
            OrderItemAllocation line, int quantity) {
        try {
            List<OrderPricingCalculator.UnitAllocation> units =
                    JSON.readValue(line.getUnitsJson(), new TypeReference<>() {});
            if (units == null || units.isEmpty() || units.size() > 4)
                throw new IllegalArgumentException();
            int next = 1;
            long payable = 0, merchant = 0, platform = 0, packaging = 0;
            for (var unit : units) {
                if (unit == null
                        || unit.firstUnitNo() != next
                        || unit.quantity() < 1
                        || unit.quantity() > quantity - next + 1)
                    throw new IllegalArgumentException();
                next = Math.addExact(next, unit.quantity());
                payable = add(payable, multiply(cents(unit.payableAmount()), unit.quantity()));
                merchant = add(merchant, multiply(cents(unit.merchantDiscount()), unit.quantity()));
                platform = add(platform, multiply(cents(unit.platformDiscount()), unit.quantity()));
                packaging = add(packaging, multiply(cents(unit.packagingFee()), unit.quantity()));
            }
            if (next != quantity + 1
                    || payable != cents(line.getPayableAmount())
                    || merchant != cents(line.getMerchantDiscount())
                    || platform != cents(line.getPlatformDiscount())
                    || packaging != cents(line.getPackagingFee())
                    || add(add(payable, merchant), platform) != cents(line.getGrossAmount()))
                throw new IllegalArgumentException();
            return units;
        } catch (Exception invalid) {
            throw new BusinessException("原订单逐件分配快照不完整，需核查后申请售后");
        }
    }

    private long cents(BigDecimal amount) {
        if (amount == null || amount.signum() < 0) throw new BusinessException("退款金额必须为非负金额");
        try {
            return amount.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).longValueExact();
        } catch (ArithmeticException invalid) {
            throw new BusinessException("退款金额必须精确到分");
        }
    }

    private long add(long left, long right) {
        try {
            return Math.addExact(left, right);
        } catch (ArithmeticException invalid) {
            throw new BusinessException("退款金额超出范围");
        }
    }

    private long multiply(long value, int quantity) {
        try {
            return Math.multiplyExact(value, quantity);
        } catch (ArithmeticException invalid) {
            throw new BusinessException("退款金额超出范围");
        }
    }

    private BigDecimal money(long cents) {
        return BigDecimal.valueOf(cents, 2);
    }

    record LineRequest(
            OrderItemAllocation allocation,
            int originalQuantity,
            int refundedQuantity,
            int quantity) {}

    record LinePlan(
            Long orderItemId,
            int firstUnitNo,
            int quantity,
            BigDecimal goodsRefund,
            BigDecimal platformSubsidyWithdrawal,
            BigDecimal merchantDiscount) {}

    record Plan(
            List<LinePlan> items,
            BigDecimal goodsRefund,
            BigDecimal packagingRefund,
            BigDecimal deliveryRefund,
            BigDecimal platformSubsidyWithdrawal,
            BigDecimal userRefund,
            BigDecimal merchantAdjustment) {}
}
