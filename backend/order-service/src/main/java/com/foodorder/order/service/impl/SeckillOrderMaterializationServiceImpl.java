package com.foodorder.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.order.config.OrderProperties;
import com.foodorder.order.constant.OrderSourceType;
import com.foodorder.order.dto.SeckillOrderMaterializeDTO;
import com.foodorder.order.entity.Order;
import com.foodorder.order.entity.OrderItem;
import com.foodorder.order.mapper.OrderItemMapper;
import com.foodorder.order.mapper.OrderMapper;
import com.foodorder.order.service.SeckillOrderMaterializationService;
import com.foodorder.order.util.OrderNoGenerator;
import com.foodorder.order.vo.SeckillOrderMaterializationVO;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

@Service
public class SeckillOrderMaterializationServiceImpl implements SeckillOrderMaterializationService {
    private static final int MAX_INSERT_ATTEMPTS = 5;
    private static final String CONFLICT_MESSAGE = "秒杀单号已绑定不同订单数据";
    private static final BigDecimal MONEY_UPPER_BOUND = new BigDecimal("100000000");

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final OrderNoGenerator orderNoGenerator;
    private final OrderProperties properties;
    private final Clock clock;
    private final TransactionTemplate requiresNew;

    public SeckillOrderMaterializationServiceImpl(
            OrderMapper orderMapper,
            OrderItemMapper orderItemMapper,
            OrderNoGenerator orderNoGenerator,
            OrderProperties properties,
            Clock clock,
            PlatformTransactionManager transactionManager
    ) {
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
        this.orderNoGenerator = orderNoGenerator;
        this.properties = properties;
        this.clock = clock;
        if (transactionManager == null) {
            this.requiresNew = null;
        } else {
            this.requiresNew = new TransactionTemplate(transactionManager);
            this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        }
    }

    @Override
    public SeckillOrderMaterializationVO materialize(SeckillOrderMaterializeDTO dto) {
        if (dto == null) {
            throw new BusinessException("秒杀订单数据不能为空");
        }
        requireText(dto.seckillNo(), 50, "秒杀单号不能为空");
        PersistedMaterialization existing = loadBySource(dto.seckillNo());
        if (existing != null) {
            return compareAndMap(existing, dto);
        }
        validate(dto);

        for (int attempt = 0; attempt < MAX_INSERT_ATTEMPTS; attempt++) {
            Order order = buildOrder(dto, orderNoGenerator.generate());
            OrderItem item = buildItem(dto);
            try {
                executeRequiresNew(() -> {
                    orderMapper.insert(order);
                    item.setOrderId(order.getId());
                    orderItemMapper.insert(item);
                    return null;
                });
                return toVo(order);
            } catch (DuplicateKeyException duplicate) {
                PersistedMaterialization raced = loadBySource(dto.seckillNo());
                if (raced != null) {
                    return compareAndMap(raced, dto);
                }
            }
        }
        throw new BusinessException(503, "订单号生成冲突，请重试");
    }

    @Override
    public SeckillOrderMaterializationVO getBySeckillNo(String seckillNo) {
        requireText(seckillNo, 50, "秒杀单号不能为空");
        PersistedMaterialization existing = loadBySource(seckillNo);
        if (existing == null) {
            throw new BusinessException(404, "秒杀订单不存在");
        }
        validatePersisted(existing);
        return toVo(existing.order());
    }

    private void validatePersisted(PersistedMaterialization persisted) {
        Order order = persisted.order();
        OrderItem item = persisted.item();
        boolean valid = OrderSourceType.SECKILL.equals(order.getSourceType())
                && hasTextWithin(order.getSourceNo(), 50)
                && positive(order.getSourceActivityId())
                && positive(order.getUserId())
                && positive(order.getMerchantId())
                && hasTextWithin(order.getMerchantName(), 100)
                && positive(order.getAddressId())
                && isDatabaseMoney(order.getOriginalAmount(), false)
                && isDatabaseMoney(order.getDiscountAmount(), true)
                && isDatabaseMoney(order.getTotalAmount(), false)
                && amountEquals(order.getOriginalAmount().subtract(order.getTotalAmount()), order.getDiscountAmount())
                && OrderStatus.PENDING_PAYMENT.equals(order.getStatus())
                && order.getExpireTime() != null
                && hasTextWithin(order.getContactName(), 50)
                && hasTextWithin(order.getContactPhone(), 20)
                && hasTextWithin(order.getDeliveryAddress(), 255)
                && (order.getRemark() == null || order.getRemark().length() <= 200)
                && Objects.equals(item.getOrderId(), order.getId())
                && positive(item.getDishId())
                && hasTextWithin(item.getDishName(), 100)
                && (item.getDishImage() == null || item.getDishImage().length() <= 500)
                && item.getSkuId() == null
                && item.getSkuName() == null
                && item.getDishTags() == null
                && item.getSpecKey() == null
                && Objects.equals(item.getQuantity(), 1)
                && isDatabaseMoney(item.getPrice(), false)
                && isDatabaseMoney(item.getAmount(), false)
                && amountEquals(item.getAmount(), item.getPrice())
                && amountEquals(item.getAmount(), order.getTotalAmount());
        if (!valid) {
            throw new BusinessException("秒杀订单数据不完整");
        }
    }

    private PersistedMaterialization loadBySource(String seckillNo) {
        return executeRequiresNew(() -> {
            Order order = orderMapper.selectOne(new LambdaQueryWrapper<Order>()
                    .eq(Order::getSourceType, OrderSourceType.SECKILL)
                    .eq(Order::getSourceNo, seckillNo));
            if (order == null) {
                return null;
            }
            List<OrderItem> items = orderItemMapper.selectList(new LambdaQueryWrapper<OrderItem>()
                    .eq(OrderItem::getOrderId, order.getId())
                    .orderByAsc(OrderItem::getId));
            if (items.size() != 1) {
                throw conflict();
            }
            return new PersistedMaterialization(order, items.get(0));
        });
    }

    private SeckillOrderMaterializationVO compareAndMap(
            PersistedMaterialization persisted,
            SeckillOrderMaterializeDTO dto
    ) {
        Order order = persisted.order();
        OrderItem item = persisted.item();
        if (dto.activityId() == null || dto.userId() == null || dto.merchantId() == null || dto.dishId() == null
                || dto.quantity() == null || dto.originalPrice() == null || dto.seckillPrice() == null
                || dto.amount() == null || dto.addressId() == null || dto.merchantName() == null
                || dto.dishName() == null || dto.contactName() == null || dto.contactPhone() == null
                || dto.deliveryAddress() == null) {
            throw conflict();
        }
        BigDecimal originalAmount = dto.originalPrice().multiply(BigDecimal.valueOf(dto.quantity()));
        BigDecimal discountAmount = originalAmount.subtract(dto.amount());
        boolean matches = Objects.equals(order.getSourceType(), OrderSourceType.SECKILL)
                && Objects.equals(order.getSourceNo(), dto.seckillNo())
                && Objects.equals(order.getSourceActivityId(), dto.activityId())
                && Objects.equals(order.getUserId(), dto.userId())
                && Objects.equals(order.getMerchantId(), dto.merchantId())
                && Objects.equals(order.getMerchantName(), dto.merchantName())
                && Objects.equals(order.getAddressId(), dto.addressId())
                && amountEquals(order.getOriginalAmount(), originalAmount)
                && amountEquals(order.getDiscountAmount(), discountAmount)
                && amountEquals(order.getTotalAmount(), dto.amount())
                && Objects.equals(order.getStatus(), OrderStatus.PENDING_PAYMENT)
                // 刻意【不】比对 expireTime：它是首次落库时用那一单自己的 createTime 算出来的
                // 派生值，不是调用方传入的事实。拿 dto 重算再比对，等于要求重试请求必须
                // 复现当初的 createTime —— 而调用方并不持有它，重算必然对不上。
                // expireTime 非空由 validatePersisted 兜底；此处只比对调用方真正提供的字段。
                && Objects.equals(order.getContactName(), dto.contactName())
                && Objects.equals(order.getContactPhone(), dto.contactPhone())
                && Objects.equals(order.getDeliveryAddress(), dto.deliveryAddress())
                && Objects.equals(order.getRemark(), dto.remark())
                && Objects.equals(item.getOrderId(), order.getId())
                && Objects.equals(item.getDishId(), dto.dishId())
                && Objects.equals(item.getDishName(), dto.dishName())
                && Objects.equals(item.getDishImage(), dto.dishImage())
                && item.getSkuId() == null
                && item.getSkuName() == null
                && item.getDishTags() == null
                && item.getSpecKey() == null
                && Objects.equals(item.getQuantity(), dto.quantity())
                && amountEquals(item.getPrice(), dto.seckillPrice())
                && amountEquals(item.getAmount(), dto.amount());
        if (!matches) {
            throw conflict();
        }
        validate(dto);
        validatePersisted(persisted);
        return toVo(order);
    }

    private Order buildOrder(SeckillOrderMaterializeDTO dto, String orderNo) {
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), clock.getZone());
        BigDecimal originalPrice = requireMoney(dto.originalPrice(), "原价");
        BigDecimal amount = requireMoney(dto.amount(), "订单金额");
        BigDecimal originalAmount = requireMoney(
                originalPrice.multiply(BigDecimal.valueOf(dto.quantity())), "订单原金额");
        BigDecimal discountAmount = requireNonNegativeMoney(originalAmount.subtract(amount), "优惠金额");
        Order order = new Order();
        order.setOrderNo(orderNo);
        order.setSourceType(OrderSourceType.SECKILL);
        order.setSourceNo(dto.seckillNo());
        order.setSourceActivityId(dto.activityId());
        order.setUserId(dto.userId());
        order.setMerchantId(dto.merchantId());
        order.setMerchantName(dto.merchantName());
        order.setOriginalAmount(originalAmount);
        order.setDiscountAmount(discountAmount);
        order.setTotalAmount(amount);
        order.setStatus(OrderStatus.PENDING_PAYMENT);
        order.setAddressId(dto.addressId());
        order.setContactName(dto.contactName());
        order.setContactPhone(dto.contactPhone());
        order.setDeliveryAddress(dto.deliveryAddress());
        order.setRemark(dto.remark());
        order.setExpireTime(paymentDeadline(now, dto.activityEndTime()));
        order.setCreateTime(now);
        order.setUpdateTime(now);
        return order;
    }

    private OrderItem buildItem(SeckillOrderMaterializeDTO dto) {
        OrderItem item = new OrderItem();
        item.setDishId(dto.dishId());
        item.setDishName(dto.dishName());
        item.setDishImage(dto.dishImage());
        item.setPrice(requireMoney(dto.seckillPrice(), "秒杀价"));
        item.setQuantity(dto.quantity());
        item.setAmount(requireMoney(dto.amount(), "订单金额"));
        item.setCreateTime(LocalDateTime.ofInstant(clock.instant(), clock.getZone()));
        return item;
    }

    private void validate(SeckillOrderMaterializeDTO dto) {
        if (dto == null) {
            throw new BusinessException("秒杀订单数据不能为空");
        }
        requireText(dto.seckillNo(), 50, "秒杀单号不能为空");
        requirePositive(dto.activityId(), "活动ID必须为正数");
        if (dto.activityEndTime() == null) {
            throw new BusinessException("活动结束时间不能为空");
        }
        requirePositive(dto.userId(), "用户ID必须为正数");
        requirePositive(dto.merchantId(), "商家ID必须为正数");
        requirePositive(dto.dishId(), "菜品ID必须为正数");
        requireText(dto.merchantName(), 100, "商家名称不能为空");
        requireText(dto.dishName(), 100, "菜品名称不能为空");
        requireNullableLength(dto.dishImage(), 500, "菜品图片不能超过500个字符");
        requirePositive(dto.addressId(), "地址ID必须为正数");
        requireText(dto.contactName(), 50, "联系人不能为空");
        requireText(dto.contactPhone(), 20, "联系电话不能为空");
        requireText(dto.deliveryAddress(), 255, "配送地址不能为空");
        requireNullableLength(dto.remark(), 200, "备注不能超过200个字符");
        if (!Objects.equals(dto.quantity(), 1)) {
            throw new BusinessException("秒杀订单数量必须为1");
        }
        BigDecimal originalPrice = requireMoney(dto.originalPrice(), "原价");
        BigDecimal seckillPrice = requireMoney(dto.seckillPrice(), "秒杀价");
        BigDecimal amount = requireMoney(dto.amount(), "订单金额");
        BigDecimal expectedAmount = requireMoney(
                seckillPrice.multiply(BigDecimal.valueOf(dto.quantity())), "订单金额");
        if (!amountEquals(amount, expectedAmount)) {
            throw new BusinessException("订单金额与秒杀价不一致");
        }
        if (originalPrice.compareTo(seckillPrice) < 0) {
            throw new BusinessException("原价不能低于秒杀价");
        }
        BigDecimal originalAmount = requireMoney(
                originalPrice.multiply(BigDecimal.valueOf(dto.quantity())), "订单原金额");
        requireNonNegativeMoney(originalAmount.subtract(amount), "优惠金额");
    }

    private LocalDateTime paymentDeadline(
            LocalDateTime createTime, LocalDateTime activityEndTime) {
        if (createTime == null || activityEndTime == null) {
            throw new BusinessException("秒杀支付时间数据不完整");
        }
        LocalDateTime orderDeadline = createTime.plus(properties.seckillPaymentTimeout());
        LocalDateTime activityDeadline = activityEndTime.plus(
                properties.seckillPaymentGraceAfterActivity());
        return orderDeadline.isBefore(activityDeadline) ? orderDeadline : activityDeadline;
    }

    private SeckillOrderMaterializationVO toVo(Order order) {
        if (order == null || order.getId() == null || order.getId() <= 0
                || order.getOrderNo() == null || order.getOrderNo().isBlank() || order.getOrderNo().length() > 50
                || order.getTotalAmount() == null || order.getTotalAmount().signum() <= 0
                || !OrderStatus.PENDING_PAYMENT.equals(order.getStatus())
                || order.getExpireTime() == null) {
            throw new BusinessException("秒杀订单返回数据不完整");
        }
        return new SeckillOrderMaterializationVO(
                order.getId(), order.getOrderNo(), order.getTotalAmount(), order.getStatus(), order.getExpireTime());
    }

    private <T> T executeRequiresNew(Supplier<T> action) {
        if (requiresNew == null) {
            return action.get();
        }
        return requiresNew.execute(status -> action.get());
    }

    private boolean amountEquals(BigDecimal first, BigDecimal second) {
        return first != null && second != null && first.compareTo(second) == 0;
    }

    private boolean positive(Long value) {
        return value != null && value > 0;
    }

    private boolean isDatabaseMoney(BigDecimal value, boolean allowZero) {
        if (value == null || (allowZero ? value.signum() < 0 : value.signum() <= 0)) {
            return false;
        }
        try {
            return value.setScale(2, RoundingMode.UNNECESSARY).compareTo(MONEY_UPPER_BOUND) < 0;
        } catch (ArithmeticException ignored) {
            return false;
        }
    }

    private boolean hasTextWithin(String value, int maxLength) {
        return value != null && !value.isBlank() && value.length() <= maxLength;
    }

    private void requirePositive(Long value, String message) {
        if (value == null || value <= 0) {
            throw new BusinessException(message);
        }
    }

    private BigDecimal requireMoney(BigDecimal value, String field) {
        if (value == null || value.signum() <= 0) {
            throw new BusinessException(field + "必须为正数");
        }
        return normalizeMoney(value, field);
    }

    private BigDecimal requireNonNegativeMoney(BigDecimal value, String field) {
        if (value == null || value.signum() < 0) {
            throw new BusinessException(field + "不能为负数");
        }
        return normalizeMoney(value, field);
    }

    private BigDecimal normalizeMoney(BigDecimal value, String field) {
        BigDecimal normalized;
        try {
            normalized = value.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException ignored) {
            throw new BusinessException(field + "最多保留2位小数");
        }
        if (normalized.compareTo(MONEY_UPPER_BOUND) >= 0) {
            throw new BusinessException(field + "超出金额范围");
        }
        return normalized;
    }

    private void requireText(String value, int maxLength, String message) {
        if (value == null || value.isBlank() || value.length() > maxLength) {
            throw new BusinessException(message);
        }
    }

    private void requireNullableLength(String value, int maxLength, String message) {
        if (value != null && value.length() > maxLength) {
            throw new BusinessException(message);
        }
    }

    private BusinessException conflict() {
        return new BusinessException(CONFLICT_MESSAGE);
    }

    private record PersistedMaterialization(Order order, OrderItem item) {
    }
}
