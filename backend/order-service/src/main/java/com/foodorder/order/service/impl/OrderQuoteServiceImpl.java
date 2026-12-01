package com.foodorder.order.service.impl;

import com.foodorder.order.constant.OrderSourceType;
import com.foodorder.order.dto.AssistantOrderPreviewRequest;
import com.foodorder.order.vo.AssistantOrderPreviewVO;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.common.result.Result;
import com.foodorder.order.client.AddressInternalClient;
import com.foodorder.order.client.MarketingInternalClient;
import com.foodorder.order.client.MerchantInternalClient;
import com.foodorder.order.client.ProductInternalClient;
import com.foodorder.order.client.dto.BusinessEligibilityDTO;
import com.foodorder.order.client.dto.InternalDeliveryAddressDTO;
import com.foodorder.order.client.dto.ProductDishSnapshotDTO;
import com.foodorder.order.client.dto.ProductDishSkuSnapshotDTO;
import com.foodorder.order.client.dto.PromotionSnapshotDTO;
import com.foodorder.order.config.OrderPricingProperties;
import com.foodorder.order.dto.OrderQuoteDTO;
import com.foodorder.order.dto.OrderCreateDTO;
import com.foodorder.order.entity.Cart;
import com.foodorder.order.entity.OrderItem;
import com.foodorder.order.entity.OrderQuote;
import com.foodorder.order.mapper.CartMapper;
import com.foodorder.order.mapper.OrderQuoteMapper;
import com.foodorder.order.service.OrderQuoteService;
import com.foodorder.order.vo.OrderQuoteVO;
import com.foodorder.order.vo.OrderQuoteVO.QuoteItemVO;
import com.foodorder.order.vo.OrderQuoteVO.QuotePromotionVO;
import com.foodorder.order.vo.OrderQuoteVO.UnitAllocationVO;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import static com.foodorder.common.security.RequestIdentity.requireUserId;

@Service
public class OrderQuoteServiceImpl implements OrderQuoteService {
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("99999999.99");
    private final CartMapper cartMapper;
    private final OrderQuoteMapper quoteMapper;
    private final ProductInternalClient productClient;
    private final MerchantInternalClient merchantClient;
    private final MarketingInternalClient marketingClient;
    private final AddressInternalClient addressClient;
    private final OrderPricingProperties properties;
    private final Clock clock;
    private final ObjectMapper json;
    private final com.foodorder.order.config.OrderFulfillmentProperties fulfillmentProperties;
    private final OrderPricingCalculator calculator = new OrderPricingCalculator();

    public OrderQuoteServiceImpl(
            CartMapper cartMapper,
            OrderQuoteMapper quoteMapper,
            ProductInternalClient productClient,
            MerchantInternalClient merchantClient,
            MarketingInternalClient marketingClient,
            AddressInternalClient addressClient,
            OrderPricingProperties properties,
            Clock clock,
            ObjectMapper json) {
        this(
                cartMapper,
                quoteMapper,
                productClient,
                merchantClient,
                marketingClient,
                addressClient,
                properties,
                clock,
                json,
                null);
    }

    @Autowired
    public OrderQuoteServiceImpl(
            CartMapper cartMapper,
            OrderQuoteMapper quoteMapper,
            ProductInternalClient productClient,
            MerchantInternalClient merchantClient,
            MarketingInternalClient marketingClient,
            AddressInternalClient addressClient,
            OrderPricingProperties properties,
            Clock clock,
            ObjectMapper json,
            com.foodorder.order.config.OrderFulfillmentProperties fulfillmentProperties) {
        this.fulfillmentProperties =
                fulfillmentProperties == null
                        ? com.foodorder.order.config.OrderFulfillmentProperties.disabled()
                        : fulfillmentProperties;
        this.cartMapper = cartMapper;
        this.quoteMapper = quoteMapper;
        this.productClient = productClient;
        this.merchantClient = merchantClient;
        this.marketingClient = marketingClient;
        this.addressClient = addressClient;
        this.properties = properties;
        this.clock = clock;
        this.json = json;
    }

    @Override
    public OrderQuoteVO createQuote(Long userId, OrderQuoteDTO dto) {
        PreparedQuote prepared = prepareQuote(userId, dto, true);
        // 所有远程读取已完成，只有本地不可变插入。
        if (quoteMapper.insert(prepared.quote()) <= 0) {
            throw new BusinessException(503, "报价保存失败，请重试");
        }
        return toVO(prepared.quote(), prepared.facts());
    }

    PreparedQuote verifyForCreation(Long userId, OrderCreateDTO dto) {
        return verifyForCreation(userId, dto, OrderSourceType.NORMAL);
    }

    PreparedQuote verifyForCreation(Long userId, OrderCreateDTO dto, String sourceType) {
        boolean assistant = OrderSourceType.AI_ASSISTANT.equals(sourceType);
        if (!properties.pricingV2Create()
                || assistant && !properties.assistantV2Create()
                || !("DELIVERY".equals(dto.getFulfillmentMode())
                        || !assistant && "PICKUP".equals(dto.getFulfillmentMode()))) {
            throw new BusinessException(409, "新计价下单尚未开放");
        }
        if (dto.getQuoteNo() == null || !dto.getQuoteNo().matches("Q[a-f0-9]{32}")) {
            throw new BusinessException("必须提供有效报价号");
        }
        OrderQuote saved = requireOwnedQuote(userId, dto.getQuoteNo());
        if ("PICKUP".equals(dto.getFulfillmentMode())
                && !fulfillmentProperties.canCreatePickup(saved.getMerchantId())) {
            throw new BusinessException(409, "该门店尚未开放自提下单");
        }
        if (!properties.canCreateDelivery(saved.getMerchantId())) {
            throw new BusinessException(409, "该门店尚未开放新计价下单");
        }
        if (!Objects.equals(saved.getFulfillmentMode(), dto.getFulfillmentMode())
                || !Objects.equals(saved.getAddressId(), dto.getAddressId())
                || !Objects.equals(saved.getCouponId(), dto.getCouponId())) {
            throw new BusinessException(409, "报价参数已变化，请重新报价并确认");
        }
        OrderQuoteDTO request = new OrderQuoteDTO();
        request.setFulfillmentMode(dto.getFulfillmentMode());
        request.setAddressId(dto.getAddressId());
        request.setCouponId(dto.getCouponId());
        PreparedQuote fresh = prepareQuote(userId, request, false);
        OrderQuote current = fresh.quote();
        if (!Objects.equals(saved.getPricingVersion(), current.getPricingVersion())
                || !Objects.equals(saved.getCartDigest(), current.getCartDigest())
                || !Objects.equals(saved.getProductDigest(), current.getProductDigest())
                || !Objects.equals(saved.getBusinessDigest(), current.getBusinessDigest())
                || !Objects.equals(saved.getPromotionDigest(), current.getPromotionDigest())
                || !sameAmounts(saved, current)) {
            throw new BusinessException(409, "商品、规则或金额已变化，请重新报价并确认");
        }
        // 接受重新核验的一组事实；不产生第二条报价、不重写已确认报价。
        current.setQuoteNo(saved.getQuoteNo());
        current.setExpiresAt(saved.getExpiresAt());
        return fresh;
    }

    public boolean canCreateAssistantDelivery(Long merchantId) {
        return properties.canCreateAssistantDelivery(merchantId);
    }

    public AssistantOrderPreviewVO createAssistantPreview(
            Long userId, AssistantOrderPreviewRequest request) {
        OrderQuoteDTO dto = new OrderQuoteDTO();
        dto.setFulfillmentMode(request.getFulfillmentMode());
        dto.setAddressId(request.getAddressId());
        dto.setCouponId(request.getCouponId());
        if (!"DELIVERY".equals(dto.getFulfillmentMode())) {
            throw new BusinessException(409, "助手新计价当前仅支持配送");
        }
        PreparedQuote prepared = prepareQuote(userId, dto, true);
        if (prepared.items().size() > 10) {
            throw new BusinessException(409, "购物车商品超过10项，请先整理后再下单");
        }
        if (quoteMapper.insert(prepared.quote()) != 1) {
            throw new BusinessException(503, "报价保存失败");
        }
        var quote = prepared.quote();
        var facts = prepared.facts();
        var address = facts.address();
        boolean canCreate = canCreateAssistantDelivery(quote.getMerchantId());
        // 展示和金融事实取自同一组已保存快照，避免二次地址读取跨越用户编辑。
        return new AssistantOrderPreviewVO(
                assistantPreviewVersion(quote.getQuoteNo()),
                quote.getExpiresAt().toInstant(ZoneOffset.UTC),
                quote.getMerchantId(),
                quote.getMerchantName(),
                quote.getGoodsAmount(),
                facts.promotions().get(0).appliedDiscount(),
                facts.coupon() == null
                        ? BigDecimal.ZERO
                        : facts.promotions().get(1).appliedDiscount(),
                quote.getMerchantDiscount().add(quote.getPlatformDiscount()),
                quote.getTotalAmount(),
                quote.getAddressId(),
                maskName(address.contactName()),
                maskPhone(address.contactPhone()),
                Objects.toString(address.province(), "")
                        + Objects.toString(address.city(), "")
                        + Objects.toString(address.district(), ""),
                quote.getCouponId(),
                request.getRemark(),
                facts.items().stream()
                        .map(
                                item ->
                                        new AssistantOrderPreviewVO.Item(
                                                item.cartId(),
                                                item.dishId(),
                                                item.skuId(),
                                                item.name(),
                                                item.skuName(),
                                                item.unitPrice(),
                                                item.quantity(),
                                                item.grossAmount()))
                        .toList(),
                quote.getQuoteNo(),
                "DELIVERY",
                OrderPricingSnapshotMapper.INSTANCE.toQuoteChargeVO(quote),
                canCreate,
                canCreate ? null : "助手新计价下单尚未开放");
    }

    public String assistantPreviewVersion(String quoteNo) {
        return digest(quoteNo);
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

    private boolean sameAmounts(OrderQuote saved, OrderQuote current) {
        return saved.getGoodsAmount().compareTo(current.getGoodsAmount()) == 0
                && saved.getMerchantDiscount().compareTo(current.getMerchantDiscount()) == 0
                && saved.getPlatformDiscount().compareTo(current.getPlatformDiscount()) == 0
                && saved.getPackagingFee().compareTo(current.getPackagingFee()) == 0
                && saved.getDeliveryFee().compareTo(current.getDeliveryFee()) == 0
                && saved.getTotalAmount().compareTo(current.getTotalAmount()) == 0;
    }

    String cartDigest(Long userId, String mode, Long addressId, Long couponId, List<Cart> carts) {
        return digest(
                Arrays.asList(
                        userId,
                        mode,
                        addressId,
                        couponId,
                        carts.stream()
                                .sorted(Comparator.comparing(Cart::getId))
                                .map(
                                        cart ->
                                                Arrays.asList(
                                                        cart.getId(),
                                                        cart.getMerchantId(),
                                                        cart.getDishId(),
                                                        cart.getSkuId(),
                                                        cart.getQuantity(),
                                                        cart.getSpecKey(),
                                                        cart.getDishTags()))
                                .toList()));
    }

    private PreparedQuote prepareQuote(Long userId, OrderQuoteDTO dto, boolean preview) {
        requireUserId(userId);
        validateRequest(dto);
        if (preview && !properties.quotePreviewEnabled()) {
            throw new BusinessException(409, "报价预览尚未开放");
        }
        List<Cart> carts =
                cartMapper.selectByUserIdForOrder(userId, CartMapper.MAX_ITEMS_PER_USER + 1);
        if (carts == null || carts.isEmpty()) {
            throw new BusinessException("购物车为空");
        }
        if (carts.size() > CartMapper.MAX_ITEMS_PER_USER) {
            throw new BusinessException("购物车商品种类超过上限");
        }
        for (Cart cart : carts) {
            if (cart == null
                    || cart.getId() == null
                    || cart.getDishId() == null
                    || cart.getMerchantId() == null
                    || !userId.equals(cart.getUserId())
                    || cart.getQuantity() == null
                    || cart.getQuantity() <= 0) {
                throw new BusinessException(409, "购物车内容无效，请刷新后重试");
            }
        }
        carts = carts.stream().sorted(Comparator.comparing(Cart::getId)).toList();
        Long merchantId = carts.get(0).getMerchantId();
        if (carts.stream().anyMatch(cart -> !merchantId.equals(cart.getMerchantId()))) {
            throw new BusinessException("请先保留同一门店的购物车商品");
        }
        if (preview && !properties.previewMerchantIds().contains(merchantId)) {
            throw new BusinessException(409, "该门店尚未开放报价预览");
        }
        List<Long> ids = carts.stream().map(Cart::getDishId).distinct().toList();
        List<ProductDishSnapshotDTO> dishes = data(productClient.listDishes(ids), "商品快照查询失败");
        Map<Long, ProductDishSnapshotDTO> dishMap =
                dishes.stream()
                        .filter(Objects::nonNull)
                        .collect(
                                Collectors.toMap(
                                        ProductDishSnapshotDTO::getId,
                                        Function.identity(),
                                        (first, second) -> first));
        List<SelectedItem> selected = selectItems(carts, dishMap, merchantId);
        List<OrderPricingCalculator.PricingItem> pricingItems =
                selected.stream().map(SelectedItem::pricing).toList();
        BigDecimal goods =
                calculator
                        .calculate(pricingItems, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)
                        .goodsAmount();
        requireMoney(goods, "商品总金额");

        InternalDeliveryAddressDTO address = null;
        if ("DELIVERY".equals(dto.getFulfillmentMode())) {
            address = data(addressClient.deliveryAddress(userId, dto.getAddressId()), "地址查询失败");
            if (!dto.getAddressId().equals(address.addressId())) {
                throw new BusinessException(503, "地址快照不完整");
            }
            if (address.serviceAreaCode() == null || address.serviceAreaCode().isBlank()) {
                throw new BusinessException(409, "请先为收货地址补充配送服务区域");
            }
        }
        BusinessEligibilityDTO business =
                data(
                        merchantClient.businessEligibility(
                                merchantId,
                                dto.getFulfillmentMode(),
                                address == null ? null : address.serviceAreaCode(),
                                goods),
                        "经营规则查询失败");
        if (!business.allowed()) {
            throw new BusinessException(
                    409, business.reason() == null ? "当前订单不满足门店接单条件" : business.reason());
        }
        if (!merchantId.equals(business.merchantId())
                || business.ruleVersion() == null
                || business.ruleVersion() <= 0) {
            throw new BusinessException(503, "经营规则快照不完整");
        }
        requireMoney(business.deliveryFee(), "配送费");
        requireMoney(business.minimumAmount(), "起送金额");
        if ("PICKUP".equals(dto.getFulfillmentMode()) && business.deliveryFee().signum() != 0) {
            throw new BusinessException(503, "自提费用快照无效");
        }

        PromotionSnapshotDTO activity =
                promotion(
                        data(marketingClient.activitySnapshot(goods, merchantId), "活动快照查询失败"),
                        "ACTIVITY",
                        null,
                        merchantId);
        BigDecimal activityAmount = activity.discountAmount().min(goods);
        PromotionSnapshotDTO coupon =
                dto.getCouponId() == null
                        ? null
                        : promotion(
                                data(
                                        marketingClient.couponSnapshot(
                                                userId, dto.getCouponId(), goods, merchantId),
                                        "优惠券快照查询失败"),
                                "COUPON",
                                dto.getCouponId(),
                                merchantId);
        BigDecimal couponAmount =
                coupon == null
                        ? BigDecimal.ZERO
                        : coupon.discountAmount().min(goods.subtract(activityAmount));
        BigDecimal merchantDiscount =
                "MERCHANT".equals(activity.bearer()) ? activityAmount : BigDecimal.ZERO;
        BigDecimal platformDiscount =
                "PLATFORM".equals(activity.bearer()) ? activityAmount : BigDecimal.ZERO;
        if (coupon != null) {
            if ("MERCHANT".equals(coupon.bearer())) {
                merchantDiscount = merchantDiscount.add(couponAmount);
            } else {
                platformDiscount = platformDiscount.add(couponAmount);
            }
        }
        var prices =
                calculator.calculate(
                        pricingItems, merchantDiscount, platformDiscount, business.deliveryFee());
        requireMoney(prices.totalAmount(), "报价总金额");
        if (business.settlementRuleVersion() != null) {
            var rule =
                    com.foodorder.common.settlement.SettlementRule.parse(
                            business.settlementRuleVersion());
            if (rule.goodsOnly())
                business =
                        business.withSettlementRule(
                                rule.withGoodsBase(
                                                prices.goodsAmount()
                                                        .subtract(prices.merchantDiscount())
                                                        .movePointRight(2)
                                                        .longValueExact())
                                        .version());
        }
        List<QuoteItemVO> items = new ArrayList<>(selected.size());
        for (int i = 0; i < selected.size(); i++) {
            SelectedItem item = selected.get(i);
            var allocation = prices.items().get(i);
            var units =
                    calculator.splitUnits(item.pricing(), allocation).stream()
                            .map(
                                    unit ->
                                            new UnitAllocationVO(
                                                    unit.firstUnitNo(),
                                                    unit.quantity(),
                                                    unit.merchantDiscount(),
                                                    unit.platformDiscount(),
                                                    unit.packagingFee(),
                                                    unit.payableAmount()))
                            .toList();
            items.add(
                    new QuoteItemVO(
                            i + 1,
                            item.cart().getId(),
                            item.cart().getDishId(),
                            item.cart().getSkuId(),
                            item.dish().getName(),
                            item.skuName(),
                            item.dish().getPriceVersion(),
                            item.cart().getQuantity(),
                            item.pricing().unitPrice(),
                            item.pricing().unitPackagingFee(),
                            allocation.grossAmount(),
                            allocation.merchantDiscount(),
                            allocation.platformDiscount(),
                            allocation.packagingFee(),
                            allocation.payableAmount(),
                            units));
        }
        List<QuotePromotionVO> promotions = new ArrayList<>();
        promotions.add(toPromotion(activity, activityAmount));
        if (coupon != null) {
            promotions.add(toPromotion(coupon, couponAmount));
        }
        QuoteFacts facts =
                new QuoteFacts(
                        List.copyOf(items),
                        List.copyOf(promotions),
                        address,
                        business,
                        activity,
                        coupon);
        OrderQuote quote = new OrderQuote();
        quote.setQuoteNo("Q" + UUID.randomUUID().toString().replace("-", ""));
        quote.setUserId(userId);
        quote.setMerchantId(merchantId);
        quote.setMerchantName(business.merchantName());
        quote.setFulfillmentMode(dto.getFulfillmentMode());
        quote.setAddressId(address == null ? null : address.addressId());
        quote.setCouponId(dto.getCouponId());
        quote.setRuleVersion(business.ruleVersion());
        quote.setPricingVersion(2);
        quote.setCartDigest(
                cartDigest(
                        userId,
                        dto.getFulfillmentMode(),
                        quote.getAddressId(),
                        dto.getCouponId(),
                        carts));
        quote.setProductDigest(
                digest(
                        selected.stream()
                                .map(
                                        item ->
                                                Arrays.asList(
                                                        item.dish().getId(),
                                                        item.cart().getSkuId(),
                                                        item.dish().getPriceVersion(),
                                                        canonicalMoney(item.pricing().unitPrice()),
                                                        canonicalMoney(
                                                                item.pricing().unitPackagingFee())))
                                .toList()));
        quote.setBusinessDigest(digest(Arrays.asList(business, address)));
        quote.setPromotionDigest(
                digest(
                        Arrays.asList(
                                promotionFacts(activity),
                                coupon == null ? null : promotionFacts(coupon))));
        quote.setGoodsAmount(prices.goodsAmount());
        quote.setMerchantDiscount(prices.merchantDiscount());
        quote.setPlatformDiscount(prices.platformDiscount());
        quote.setPackagingFee(prices.packagingFee());
        quote.setDeliveryFee(prices.deliveryFee());
        quote.setTotalAmount(prices.totalAmount());
        quote.setSnapshotJson(write(facts));
        LocalDateTime now = utcNow().truncatedTo(ChronoUnit.MICROS);
        quote.setCreateTime(now);
        quote.setExpiresAt(now.plus(properties.quoteTtl()).truncatedTo(ChronoUnit.MICROS));
        List<OrderItem> orderItems =
                selected.stream()
                        .map(
                                item -> {
                                    OrderItem row = new OrderItem();
                                    row.setDishId(item.cart().getDishId());
                                    row.setSkuId(item.cart().getSkuId());
                                    row.setDishName(item.dish().getName());
                                    row.setDishImage(item.dish().getImage());
                                    row.setSkuName(item.skuName());
                                    row.setPrice(item.pricing().unitPrice());
                                    row.setQuantity(item.cart().getQuantity());
                                    row.setAmount(
                                            item.pricing()
                                                    .unitPrice()
                                                    .multiply(
                                                            BigDecimal.valueOf(
                                                                    item.cart().getQuantity())));
                                    row.setSpecKey(item.cart().getSpecKey());
                                    row.setDishTags(item.cart().getDishTags());
                                    return row;
                                })
                        .toList();
        return new PreparedQuote(quote, facts, carts, orderItems);
    }

    @Override
    public OrderQuoteVO getQuote(Long userId, String quoteNo) {
        OrderQuote quote = requireOwnedQuote(userId, quoteNo);
        try {
            return toVO(quote, json.readValue(quote.getSnapshotJson(), QuoteFacts.class));
        } catch (JsonProcessingException exception) {
            throw new BusinessException(503, "报价快照读取失败");
        }
    }

    private OrderQuote requireOwnedQuote(Long userId, String quoteNo) {
        requireUserId(userId);
        if (quoteNo == null || !quoteNo.matches("Q[a-f0-9]{32}")) {
            throw new BusinessException("报价号无效");
        }
        OrderQuote quote = quoteMapper.selectOwned(quoteNo, userId);
        if (quote == null || !userId.equals(quote.getUserId())) {
            throw new BusinessException(404, "报价不存在或无权使用");
        }
        if (!utcNow().isBefore(quote.getExpiresAt())) {
            throw new BusinessException(409, "报价已过期，请重新报价");
        }
        return quote;
    }

    private List<SelectedItem> selectItems(
            List<Cart> carts, Map<Long, ProductDishSnapshotDTO> dishMap, Long merchantId) {
        List<SelectedItem> items = new ArrayList<>();
        Map<Long, Long> quantities = new HashMap<>();
        for (Cart cart : carts) {
            ProductDishSnapshotDTO dish = dishMap.get(cart.getDishId());
            if (dish == null
                    || !merchantId.equals(dish.getMerchantId())
                    || !Integer.valueOf(1).equals(dish.getStatus())) {
                throw new BusinessException(409, "商品归属或在售状态已变化，请刷新购物车");
            }
            if (dish.getPriceVersion() == null
                    || dish.getPriceVersion() <= 0
                    || dish.getPackagingFee() == null) {
                throw new BusinessException(503, "商品计价快照不完整");
            }
            BigDecimal price = dish.getPrice(), packaging = dish.getPackagingFee();
            String skuName = null;
            if (cart.getSkuId() != null) {
                ProductDishSkuSnapshotDTO sku =
                        dish.getSkus() == null
                                ? null
                                : dish.getSkus().stream()
                                        .filter(
                                                value ->
                                                        value != null
                                                                && cart.getSkuId()
                                                                        .equals(value.getSkuId()))
                                        .findFirst()
                                        .orElse(null);
                if (sku == null || !Integer.valueOf(1).equals(sku.getStatus())) {
                    throw new BusinessException(409, "商品规格已变化，请刷新购物车");
                }
                price = sku.getPrice();
                packaging = sku.getPackagingFee();
                skuName = sku.getSkuName();
            } else if (dish.getSkus() != null && !dish.getSkus().isEmpty()) {
                throw new BusinessException(409, "请选择商品规格后重新报价");
            }
            requireMoney(price, "商品价格");
            requireMoney(packaging, "商品包装费");
            long total = quantities.merge(dish.getId(), (long) cart.getQuantity(), Long::sum);
            if (dish.getStock() == null
                    || total > Integer.MAX_VALUE
                    || dish.getStock() >= 0 && total > dish.getStock()) {
                throw new BusinessException(409, "商品库存不足，请调整购物车");
            }
            items.add(
                    new SelectedItem(
                            cart,
                            dish,
                            skuName,
                            new OrderPricingCalculator.PricingItem(
                                    cart.getId(), price, cart.getQuantity(), packaging)));
        }
        return items;
    }

    private PromotionSnapshotDTO promotion(
            PromotionSnapshotDTO value, String kind, Long couponId, Long merchantId) {
        requireMoney(value.discountAmount(), "优惠金额");
        boolean none =
                "NONE".equals(value.bearer())
                        && value.referenceId() == null
                        && value.discountAmount().signum() == 0;
        boolean merchant =
                "MERCHANT".equals(value.bearer())
                        && merchantId.equals(value.merchantId())
                        && value.referenceId() != null;
        boolean platform =
                "PLATFORM".equals(value.bearer())
                        && value.merchantId() == null
                        && value.referenceId() != null;
        if (!kind.equals(value.kind())
                || !(none || merchant || platform)
                || couponId != null && !couponId.equals(value.referenceId())
                || value.ruleDigest() == null
                || !value.ruleDigest().matches("[a-f0-9]{64}")
                || value.ruleSnapshot() == null) {
            throw new BusinessException(503, "优惠承担方或规则快照不完整");
        }
        return value;
    }

    private void validateRequest(OrderQuoteDTO dto) {
        if (dto == null
                || !("DELIVERY".equals(dto.getFulfillmentMode())
                        || "PICKUP".equals(dto.getFulfillmentMode()))
                || !dto.isAddressValid()
                || dto.getCouponId() != null && dto.getCouponId() <= 0
                || dto.getAddressId() != null && dto.getAddressId() <= 0) {
            throw new BusinessException("报价参数无效");
        }
    }

    private void requireMoney(BigDecimal value, String field) {
        if (value == null
                || value.signum() < 0
                || value.scale() > 2
                || value.compareTo(MAX_AMOUNT) > 0) {
            throw new BusinessException(503, field + "快照无效");
        }
    }

    private <T> T data(Result<T> result, String message) {
        if (result == null) {
            throw new BusinessException(503, message);
        }
        if (result.getCode() != 200 || result.getOutcome() == OutcomeStatus.UNKNOWN) {
            throw BusinessException.fromResult(result, message);
        }
        if (result.getData() == null) {
            throw new BusinessException(503, message);
        }
        return result.getData();
    }

    private OrderQuoteVO toVO(OrderQuote quote, QuoteFacts facts) {
        OrderQuoteVO vo = OrderQuoteVoMapper.INSTANCE.toVO(quote);
        vo.setItems(facts.items());
        vo.setPromotions(facts.promotions());
        boolean canCreate =
                properties.canCreateDelivery(quote.getMerchantId())
                        && ("DELIVERY".equals(quote.getFulfillmentMode())
                                || "PICKUP".equals(quote.getFulfillmentMode())
                                        && fulfillmentProperties.canCreatePickup(
                                                quote.getMerchantId()));
        vo.setCanCreate(canCreate);
        vo.setReason(canCreate ? null : "新计价下单尚未开放");
        return vo;
    }

    private QuotePromotionVO toPromotion(PromotionSnapshotDTO value, BigDecimal applied) {
        return new QuotePromotionVO(
                value.kind(),
                value.referenceId(),
                value.bearer(),
                value.discountAmount(),
                applied,
                value.ruleDigest());
    }

    private LocalDateTime utcNow() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }

    private String canonicalMoney(BigDecimal amount) {
        return amount.setScale(2).toPlainString();
    }

    private List<?> promotionFacts(PromotionSnapshotDTO promotion) {
        return Arrays.asList(
                promotion.kind(),
                promotion.referenceId(),
                promotion.bearer(),
                promotion.merchantId(),
                canonicalMoney(promotion.discountAmount()),
                promotion.ruleDigest());
    }

    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("报价快照序列化失败", exception);
        }
    }

    private String digest(Object value) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(write(value).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private record SelectedItem(
            Cart cart,
            ProductDishSnapshotDTO dish,
            String skuName,
            OrderPricingCalculator.PricingItem pricing) {}

    record PreparedQuote(
            OrderQuote quote, QuoteFacts facts, List<Cart> carts, List<OrderItem> items) {}

    record QuoteFacts(
            List<QuoteItemVO> items,
            List<QuotePromotionVO> promotions,
            InternalDeliveryAddressDTO address,
            BusinessEligibilityDTO business,
            PromotionSnapshotDTO activity,
            PromotionSnapshotDTO coupon) {}
}
