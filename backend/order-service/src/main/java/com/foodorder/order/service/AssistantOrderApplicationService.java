package com.foodorder.order.service;

import com.foodorder.order.service.impl.OrderQuoteServiceImpl;
import org.springframework.beans.factory.annotation.Autowired;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.constant.AssistantBusinessErrorCode;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.common.result.Result;
import com.foodorder.order.client.AddressInternalClient;
import com.foodorder.order.client.MarketingInternalClient;
import com.foodorder.order.client.dto.InternalDeliveryAddressDTO;
import com.foodorder.order.dto.AssistantOrderCreateRequest;
import com.foodorder.order.dto.AssistantOrderPreviewRequest;
import com.foodorder.order.dto.OrderCreateDTO;
import com.foodorder.order.vo.AssistantOrderCreatedVO;
import com.foodorder.order.vo.AssistantOrderPreviewVO;
import com.foodorder.order.vo.CartVO;
import com.foodorder.order.vo.OrderCreateVO;
import feign.FeignException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
public class AssistantOrderApplicationService {
    private static final int MAX_PREVIEW_ITEMS = 10;
    private static final long PREVIEW_TTL_SECONDS = 300;

    private final CartService cartService;
    private final OrderService orderService;
    private final AddressInternalClient addressClient;
    private final MarketingInternalClient marketingClient;
    private final OrderQuoteServiceImpl quoteService;

    public AssistantOrderApplicationService(
            CartService cartService,
            OrderService orderService,
            AddressInternalClient addressClient,
            MarketingInternalClient marketingClient
    ) {
        this(cartService, orderService, addressClient, marketingClient, null);
    }

    @Autowired
    public AssistantOrderApplicationService(CartService cartService, OrderService orderService,
            AddressInternalClient addressClient, MarketingInternalClient marketingClient,
            OrderQuoteServiceImpl quoteService) {
        this.cartService = cartService;
        this.orderService = orderService;
        this.addressClient = addressClient;
        this.marketingClient = marketingClient;
        this.quoteService = quoteService;
    }

    public AssistantOrderPreviewVO preview(Long userId, AssistantOrderPreviewRequest request) {
        if (request.getFulfillmentMode() != null) {
            if (quoteService == null) { throw new BusinessException(409, "助手新计价下单尚未开放"); }
            return quoteService.createAssistantPreview(userId, request);
        }
        return prepare(userId, request).preview();
    }

    public AssistantOrderCreatedVO create(Long userId, AssistantOrderCreateRequest request) {
        if (request.getFulfillmentMode() != null || request.getQuoteNo() != null) {
            if (quoteService == null || !"DELIVERY".equals(request.getFulfillmentMode()) || request.getQuoteNo() == null
                    || !request.getQuoteNo().matches("Q[a-f0-9]{32}")
                    || !quoteService.assistantPreviewVersion(request.getQuoteNo()).equals(request.getPreviewVersion())) {
                throw assistantError(AssistantBusinessErrorCode.PREVIEW_STALE, "报价引用已变化，请重新预览并确认");
            }
            OrderCreateDTO order = new OrderCreateDTO();
            order.setFulfillmentMode(request.getFulfillmentMode()); order.setQuoteNo(request.getQuoteNo());
            order.setAddressId(request.getAddressId()); order.setCouponId(request.getCouponId()); order.setRemark(request.getRemark());
            // 先让创建协作者查询动作原结果；不先读取已消费购物车或过期报价。
            return AssistantOrderCreatedVO.from(orderService.createAssistantOrder(userId, order,
                    request.getActionId(), request.getExpectedPayableAmount()));
        }
        PreparedPreview prepared = prepare(userId, request);
        AssistantOrderPreviewVO preview = prepared.preview();
        if (!preview.previewVersion().equals(request.getPreviewVersion())) {
            throw assistantError(AssistantBusinessErrorCode.PREVIEW_STALE, "购物车、地址或优惠已变化，请重新预览并确认");
        }
        if (preview.payableAmount().compareTo(request.getExpectedPayableAmount()) != 0) {
            throw assistantError(AssistantBusinessErrorCode.PREVIEW_STALE, "订单金额已变化，请重新预览并确认");
        }

        InternalDeliveryAddressDTO address = prepared.address();
        OrderCreateDTO order = new OrderCreateDTO();
        order.setAddressId(address.addressId());
        order.setContactName(address.contactName());
        order.setContactPhone(address.contactPhone());
        order.setDeliveryAddress(fullAddress(address));
        order.setCouponId(request.getCouponId());
        order.setRemark(request.getRemark());
        OrderCreateVO created = orderService.createAssistantOrder(
                userId, order, request.getActionId(), request.getExpectedPayableAmount()
        );
        return AssistantOrderCreatedVO.from(created);
    }

    private PreparedPreview prepare(Long userId, AssistantOrderPreviewRequest request) {
        List<CartVO> cart = cartService.listAssistantOrderCart(userId);
        if (cart == null || cart.isEmpty()) {
            throw assistantError(AssistantBusinessErrorCode.CART_EMPTY, "购物车为空");
        }
        if (cart.size() > MAX_PREVIEW_ITEMS) {
            throw assistantError(AssistantBusinessErrorCode.CART_TOO_LARGE,
                    "购物车商品超过" + MAX_PREVIEW_ITEMS + "项，请先整理后再下单");
        }
        List<CartVO> sortedCart = cart.stream()
                .sorted(Comparator.comparing(CartVO::getId))
                .toList();
        Long merchantId = requireSingleMerchant(sortedCart);
        for (CartVO item : sortedCart) {
            if (item.getStock() == null || item.getQuantity() == null || item.getQuantity() > item.getStock()) {
                throw assistantError(AssistantBusinessErrorCode.OUT_OF_STOCK, "购物车中存在库存不足的菜品");
            }
        }

        InternalDeliveryAddressDTO address = loadAddress(userId, request.getAddressId());
        BigDecimal originalAmount = sortedCart.stream()
                .map(item -> item.getPrice().multiply(BigDecimal.valueOf(item.getQuantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal activityDiscount = nonNegative(loadActivityDiscount(originalAmount, merchantId));
        BigDecimal couponDiscount = request.getCouponId() == null
                ? BigDecimal.ZERO
                : nonNegative(loadCouponDiscount(
                        userId, request.getCouponId(), originalAmount, merchantId
                ));
        BigDecimal discountAmount = activityDiscount.add(couponDiscount).min(originalAmount);
        BigDecimal payableAmount = originalAmount.subtract(discountAmount).max(BigDecimal.ZERO);
        List<AssistantOrderPreviewVO.Item> items = sortedCart.stream()
                .map(item -> new AssistantOrderPreviewVO.Item(
                        item.getId(),
                        item.getDishId(),
                        item.getSkuId(),
                        item.getDishName(),
                        item.getDishTags(),
                        item.getPrice(),
                        item.getQuantity(),
                        item.getPrice().multiply(BigDecimal.valueOf(item.getQuantity()))
                ))
                .toList();
        String version = previewVersion(
                merchantId, address.addressId(), request.getCouponId(), originalAmount,
                activityDiscount, couponDiscount, payableAmount, items
        );
        AssistantOrderPreviewVO preview = new AssistantOrderPreviewVO(
                version,
                Instant.now().plusSeconds(PREVIEW_TTL_SECONDS),
                merchantId,
                sortedCart.get(0).getShopName(),
                originalAmount,
                activityDiscount,
                couponDiscount,
                discountAmount,
                payableAmount,
                address.addressId(),
                maskName(address.contactName()),
                maskPhone(address.contactPhone()),
                deliverySummary(address),
                request.getCouponId(),
                request.getRemark(),
                items
        );
        return new PreparedPreview(preview, address);
    }

    private Long requireSingleMerchant(List<CartVO> cart) {
        Long merchantId = cart.get(0).getMerchantId();
        boolean multiple = cart.stream()
                .anyMatch(item -> !Objects.equals(merchantId, item.getMerchantId()));
        if (multiple) {
            throw assistantError(AssistantBusinessErrorCode.CROSS_MERCHANT_CART, "暂不支持跨商家下单，请先整理购物车");
        }
        return merchantId;
    }

    private InternalDeliveryAddressDTO loadAddress(Long userId, Long addressId) {
        try {
            return requireData(
                    addressClient.deliveryAddress(userId, addressId),
                    AssistantBusinessErrorCode.ADDRESS_UNAVAILABLE,
                    "地址不存在或无权使用"
            );
        } catch (FeignException ex) {
            throw remoteError(ex, AssistantBusinessErrorCode.ADDRESS_UNAVAILABLE, "地址不存在或无权使用");
        }
    }

    private BigDecimal loadCouponDiscount(
            Long userId,
            Long couponId,
            BigDecimal originalAmount,
            Long merchantId
    ) {
        try {
            return requireData(
                    marketingClient.previewCoupon(userId, couponId, originalAmount, merchantId),
                    AssistantBusinessErrorCode.COUPON_UNAVAILABLE,
                    "优惠券不可用"
            );
        } catch (FeignException ex) {
            throw remoteError(ex, AssistantBusinessErrorCode.COUPON_UNAVAILABLE, "优惠券不可用");
        }
    }

    private BigDecimal loadActivityDiscount(BigDecimal originalAmount, Long merchantId) {
        try {
            Result<BigDecimal> result = marketingClient.calculateActivityDiscount(originalAmount, merchantId);
            if (result == null || result.getCode() != 200
                    || (result.getOutcome() != null && result.getOutcome() != OutcomeStatus.SUCCESS)) {
                String message = result == null || result.getMessage() == null
                        ? "活动优惠服务暂时不可用"
                        : result.getMessage();
                if (result != null && result.getOutcome() == OutcomeStatus.UNKNOWN) {
                    throw new BusinessException(503, message, OutcomeStatus.UNKNOWN);
                }
                throw new BusinessException(503, message);
            }
            return result.getData() == null ? BigDecimal.ZERO : result.getData();
        } catch (FeignException ex) {
            throw new BusinessException(503, "活动优惠服务暂时不可用");
        }
    }

    private <T> T requireData(
            Result<T> result,
            AssistantBusinessErrorCode errorCode,
            String fallbackMessage
    ) {
        if (result != null && result.getOutcome() != null && result.getOutcome() != OutcomeStatus.SUCCESS) {
            String message = result.getMessage() == null ? fallbackMessage : result.getMessage();
            if (result.getOutcome() == OutcomeStatus.UNKNOWN) {
                throw new BusinessException(503, message, OutcomeStatus.UNKNOWN);
            }
            throw assistantError(errorCode, message);
        }
        if (result == null || result.getCode() != 200 || result.getData() == null) {
            String message = result == null || result.getMessage() == null
                    ? fallbackMessage
                    : result.getMessage();
            if (result != null && result.getCode() >= 500) {
                throw new BusinessException(503, message);
            }
            throw assistantError(errorCode, message);
        }
        return result.getData();
    }

    private BusinessException remoteError(
            FeignException exception,
            AssistantBusinessErrorCode businessCode,
            String fallbackMessage
    ) {
        return exception.status() >= 400 && exception.status() < 500
                ? assistantError(businessCode, fallbackMessage)
                : new BusinessException(503, "业务服务暂时不可用");
    }

    private BusinessException assistantError(AssistantBusinessErrorCode code, String message) {
        return new BusinessException(code.getCode(), message);
    }

    private BigDecimal nonNegative(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value.max(BigDecimal.ZERO);
    }

    private String previewVersion(
            Long merchantId,
            Long addressId,
            Long couponId,
            BigDecimal originalAmount,
            BigDecimal activityDiscount,
            BigDecimal couponDiscount,
            BigDecimal payableAmount,
            List<AssistantOrderPreviewVO.Item> items
    ) {
        String itemSnapshot = items.stream()
                .map(item -> Stream.of(
                                item.cartItemId(), item.dishId(), item.skuId(), item.price(),
                                item.quantity(), item.selectedSpecs()
                        )
                        .map(String::valueOf)
                        .collect(Collectors.joining(":")))
                .collect(Collectors.joining("|"));
        String snapshot = Stream.of(
                        merchantId, addressId, couponId, originalAmount,
                        activityDiscount, couponDiscount, payableAmount, itemSnapshot
                )
                .map(String::valueOf)
                .collect(Collectors.joining("\n"));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(snapshot.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte value : digest) {
                hex.append(String.format("%02x", value));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }

    private String maskName(String value) {
        return value == null || value.isBlank() ? null : value.substring(0, 1) + "**";
    }

    private String maskPhone(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.length() >= 7
                ? value.substring(0, 3) + "****" + value.substring(value.length() - 4)
                : value.substring(0, Math.min(2, value.length())) + "***";
    }

    private String deliverySummary(InternalDeliveryAddressDTO address) {
        String area = joinAddress(address.province(), address.city(), address.district());
        String detail = address.detailAddress();
        String maskedDetail = detail == null || detail.isBlank()
                ? ""
                : detail.substring(0, Math.min(2, detail.length())) + "***";
        return area + maskedDetail;
    }

    private String fullAddress(InternalDeliveryAddressDTO address) {
        return joinAddress(
                address.province(), address.city(), address.district(), address.detailAddress()
        );
    }

    private String joinAddress(String... parts) {
        return Stream.of(parts)
                .filter(part -> part != null && !part.isBlank())
                .collect(Collectors.joining());
    }

    private record PreparedPreview(
            AssistantOrderPreviewVO preview,
            InternalDeliveryAddressDTO address
    ) {
    }
}
