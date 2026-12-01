package com.foodorder.order.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.order.entity.OrderItem;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 订单金额的确定性计算器。
 *
 * <p>它只处理已经取得商品快照后的本地金额计算，不读取远程服务，也不执行券核销。
 * 所有金额先转换为分，优惠依次按商品剩余金额分配，余数按订单项出现顺序分配，
 * 这样报价重放、部分退款和结算调整可以引用同一份结果。</p>
 */
final class OrderPricingCalculator {
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    PricingResult calculate(
            List<PricingItem> items,
            BigDecimal merchantDiscount,
            BigDecimal platformDiscount,
            BigDecimal packagingFee,
            BigDecimal deliveryFee) {
        return calculate(
                items, merchantDiscount, platformDiscount, packagingFee, deliveryFee, false);
    }

    PricingResult calculate(
            List<PricingItem> items,
            BigDecimal merchantDiscount,
            BigDecimal platformDiscount,
            BigDecimal deliveryFee) {
        return calculate(
                items, merchantDiscount, platformDiscount, BigDecimal.ZERO, deliveryFee, true);
    }

    private PricingResult calculate(
            List<PricingItem> items,
            BigDecimal merchantDiscount,
            BigDecimal platformDiscount,
            BigDecimal packagingFee,
            BigDecimal deliveryFee,
            boolean itemPackaging) {
        if (items == null || items.isEmpty()) {
            throw new BusinessException("订单商品不能为空");
        }
        long goodsCents = 0;
        List<Long> itemGross = new ArrayList<>(items.size());
        for (PricingItem item : items) {
            if (item == null || item.quantity() <= 0 || item.unitPrice() == null) {
                throw new BusinessException("订单商品数量或价格无效");
            }
            long gross = multiplyCents(item.unitPrice(), item.quantity());
            itemGross.add(gross);
            goodsCents = addExact(goodsCents, gross);
        }

        long merchantDiscountCents = nonNegativeCents(merchantDiscount, "商家优惠");
        long platformDiscountCents = nonNegativeCents(platformDiscount, "平台优惠");
        if (addExact(merchantDiscountCents, platformDiscountCents) > goodsCents) {
            throw new BusinessException("优惠金额不能超过商品金额");
        }
        long packagingCents = nonNegativeCents(packagingFee, "包装费");
        long deliveryCents = nonNegativeCents(deliveryFee, "配送费");
        List<Long> merchantAllocations = allocate(itemGross, merchantDiscountCents);
        List<Long> remaining = new ArrayList<>(items.size());
        for (int i = 0; i < items.size(); i++) {
            remaining.add(itemGross.get(i) - merchantAllocations.get(i));
        }
        List<Long> platformAllocations = allocate(remaining, platformDiscountCents);
        List<Long> packagingAllocations;
        if (itemPackaging) {
            packagingAllocations =
                    items.stream()
                            .map(item -> multiplyCents(item.unitPackagingFee(), item.quantity()))
                            .toList();
            packagingCents =
                    packagingAllocations.stream().reduce(0L, OrderPricingCalculator::addExact);
        } else {
            packagingAllocations = allocate(itemGross, packagingCents);
        }
        List<ItemAllocation> allocations = new ArrayList<>(items.size());
        long payableGoods = 0;
        long payablePackaging = 0;
        for (int i = 0; i < items.size(); i++) {
            long packaging = packagingAllocations.get(i);
            long payable =
                    itemGross.get(i) - merchantAllocations.get(i) - platformAllocations.get(i);
            allocations.add(
                    new ItemAllocation(
                            items.get(i).itemId(),
                            items.get(i).quantity(),
                            money(itemGross.get(i)),
                            money(merchantAllocations.get(i)),
                            money(platformAllocations.get(i)),
                            money(packaging),
                            money(payable)));
            payableGoods = addExact(payableGoods, payable);
            payablePackaging = addExact(payablePackaging, packaging);
        }
        long total = addExact(addExact(payableGoods, payablePackaging), deliveryCents);
        return new PricingResult(
                List.copyOf(allocations),
                money(goodsCents),
                money(merchantDiscountCents),
                money(platformDiscountCents),
                money(packagingCents),
                money(deliveryCents),
                money(total));
    }

    static PricingResult fromOrderItems(List<OrderItem> items) {
        if (items == null) {
            throw new BusinessException("订单商品不能为空");
        }
        List<PricingItem> pricingItems =
                items.stream()
                        .map(
                                item ->
                                        new PricingItem(
                                                item.getId(), item.getPrice(), item.getQuantity()))
                        .toList();
        return new OrderPricingCalculator()
                .calculate(
                        pricingItems,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO);
    }

    List<UnitAllocation> splitUnits(PricingItem item, ItemAllocation line) {
        long price = nonNegativeCents(item.unitPrice(), "商品价格");
        long merchant = nonNegativeCents(line.merchantDiscount(), "商家优惠");
        long platform = nonNegativeCents(line.platformDiscount(), "平台优惠");
        int quantity = item.quantity();
        long perMerchant = merchant / quantity;
        int merchantExtra = (int) (merchant % quantity);
        // 商家尾差先落到前面的单元；平台只能在各单元剩余商品额内继续分配。
        List<Long> remainingGroups =
                List.of(
                        (price - perMerchant - 1) * merchantExtra,
                        (price - perMerchant) * (quantity - merchantExtra));
        List<Long> platformGroups = allocate(remainingGroups, platform);
        List<UnitAllocation> units = new ArrayList<>(4);
        addUnitGroup(
                units,
                1,
                merchantExtra,
                price,
                perMerchant + 1,
                platformGroups.get(0),
                item.unitPackagingFee());
        addUnitGroup(
                units,
                merchantExtra + 1,
                quantity - merchantExtra,
                price,
                perMerchant,
                platformGroups.get(1),
                item.unitPackagingFee());
        return List.copyOf(units);
    }

    private void addUnitGroup(
            List<UnitAllocation> units,
            int first,
            int quantity,
            long price,
            long merchant,
            long platform,
            BigDecimal packaging) {
        if (quantity == 0) {
            return;
        }
        long perPlatform = platform / quantity;
        int extra = (int) (platform % quantity);
        if (extra > 0) {
            units.add(
                    new UnitAllocation(
                            first,
                            extra,
                            money(merchant),
                            money(perPlatform + 1),
                            packaging,
                            money(price - merchant - perPlatform - 1)));
        }
        if (quantity > extra) {
            units.add(
                    new UnitAllocation(
                            first + extra,
                            quantity - extra,
                            money(merchant),
                            money(perPlatform),
                            packaging,
                            money(price - merchant - perPlatform)));
        }
    }

    private static List<Long> allocate(List<Long> bases, long amount) {
        long baseTotal = bases.stream().reduce(0L, OrderPricingCalculator::addExact);
        List<Long> result = new ArrayList<>(bases.size());
        if (amount == 0) {
            result.addAll(Collections.nCopies(bases.size(), 0L));
            return result;
        }
        if (baseTotal == 0) {
            // 免费商品没有比例基数；将固定费用稳定地归到首个商品单元，保证总额守恒。
            result.addAll(Collections.nCopies(bases.size(), 0L));
            result.set(0, amount);
            return result;
        }
        List<AllocationRemainder> remainders = new ArrayList<>(bases.size());
        long allocated = 0;
        for (int i = 0; i < bases.size(); i++) {
            // 单个金额可用 long 表示，但比例乘积可能超出 long；整数大数只用于这一步。
            BigInteger[] divided =
                    BigInteger.valueOf(amount)
                            .multiply(BigInteger.valueOf(bases.get(i)))
                            .divideAndRemainder(BigInteger.valueOf(baseTotal));
            long floor = divided[0].longValueExact();
            long remainder = divided[1].longValueExact();
            result.add(floor);
            allocated = addExact(allocated, floor);
            remainders.add(new AllocationRemainder(i, remainder));
        }
        long leftover = amount - allocated;
        remainders.sort(
                Comparator.comparingLong(AllocationRemainder::remainder)
                        .reversed()
                        .thenComparingInt(AllocationRemainder::index));
        for (int i = 0; i < leftover; i++) {
            result.set(remainders.get(i).index(), result.get(remainders.get(i).index()) + 1);
        }
        return result;
    }

    private static long multiplyCents(BigDecimal unitPrice, int quantity) {
        long cents = nonNegativeCents(unitPrice, "商品价格");
        try {
            return Math.multiplyExact(cents, quantity);
        } catch (ArithmeticException ex) {
            throw new BusinessException("商品金额过大");
        }
    }

    private static long nonNegativeCents(BigDecimal value, String field) {
        if (value == null || value.signum() < 0 || value.scale() > 2) {
            throw new BusinessException(field + "必须为非负金额且最多两位小数");
        }
        try {
            return value.movePointRight(2).setScale(0, RoundingMode.UNNECESSARY).longValueExact();
        } catch (ArithmeticException ex) {
            throw new BusinessException(field + "金额超出范围");
        }
    }

    private static BigDecimal money(long cents) {
        return BigDecimal.valueOf(cents).divide(HUNDRED, 2, RoundingMode.UNNECESSARY);
    }

    private static long addExact(long left, long right) {
        try {
            return Math.addExact(left, right);
        } catch (ArithmeticException ex) {
            throw new BusinessException("订单金额过大");
        }
    }

    record PricingItem(
            Long itemId, BigDecimal unitPrice, int quantity, BigDecimal unitPackagingFee) {
        PricingItem(Long itemId, BigDecimal unitPrice, int quantity) {
            this(itemId, unitPrice, quantity, BigDecimal.ZERO);
        }
    }

    record ItemAllocation(
            Long itemId,
            int quantity,
            BigDecimal grossAmount,
            BigDecimal merchantDiscount,
            BigDecimal platformDiscount,
            BigDecimal packagingFee,
            BigDecimal payableAmount) {}

    record PricingResult(
            List<ItemAllocation> items,
            BigDecimal goodsAmount,
            BigDecimal merchantDiscount,
            BigDecimal platformDiscount,
            BigDecimal packagingFee,
            BigDecimal deliveryFee,
            BigDecimal totalAmount) {}

    record UnitAllocation(
            int firstUnitNo,
            int quantity,
            BigDecimal merchantDiscount,
            BigDecimal platformDiscount,
            BigDecimal packagingFee,
            BigDecimal payableAmount) {}

    private record AllocationRemainder(int index, long remainder) {}
}
