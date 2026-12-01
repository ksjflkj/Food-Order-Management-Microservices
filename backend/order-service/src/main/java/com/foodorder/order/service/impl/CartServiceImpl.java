package com.foodorder.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.foodorder.common.constant.AssistantBusinessErrorCode;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.order.client.MerchantInternalClient;
import com.foodorder.order.client.ProductInternalClient;
import com.foodorder.order.client.dto.MerchantSummaryDTO;
import com.foodorder.order.client.dto.ProductDishSnapshotDTO;
import com.foodorder.order.client.dto.ProductDishSkuSnapshotDTO;
import com.foodorder.order.dto.CartAddDTO;
import com.foodorder.order.dto.CartUpdateDTO;
import com.foodorder.order.dto.AssistantCartMutationRequest;
import com.foodorder.order.dto.AssistantCartPreviewRequest;
import com.foodorder.order.entity.Cart;
import com.foodorder.order.mapper.CartMapper;
import com.foodorder.order.service.CartService;
import com.foodorder.order.vo.AssistantCartMutationVO;
import com.foodorder.order.vo.AssistantCartPreviewVO;
import com.foodorder.order.vo.CartVO;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

@Service
public class CartServiceImpl implements CartService {
    private static final String DEFAULT_SPEC_KEY = "__default__";
    private static final String SKU_SPEC_KEY_PREFIX = "SKU:";
    private static final int ASSISTANT_CART_LIMIT = 10;

    private final CartMapper cartMapper;
    private final ProductInternalClient productInternalClient;
    private final MerchantInternalClient merchantInternalClient;
    private final TransactionTemplate capacityTransactionTemplate;

    /**
     * Keeps direct construction in the existing unit tests source-compatible.
     * The Spring application uses the transaction-manager constructor below;
     * without a transaction manager there is no production-safe cross-instance
     * capacity guarantee, so the legacy constructor is test-only fallback.
     */
    public CartServiceImpl(
            CartMapper cartMapper,
            ProductInternalClient productInternalClient,
            MerchantInternalClient merchantInternalClient
    ) {
        this(cartMapper, productInternalClient, merchantInternalClient, (TransactionTemplate) null);
    }

    @Autowired
    public CartServiceImpl(
            CartMapper cartMapper,
            ProductInternalClient productInternalClient,
            MerchantInternalClient merchantInternalClient,
            PlatformTransactionManager transactionManager
    ) {
        this(cartMapper, productInternalClient, merchantInternalClient,
                capacityTransactionTemplate(transactionManager));
    }

    CartServiceImpl(
            CartMapper cartMapper,
            ProductInternalClient productInternalClient,
            MerchantInternalClient merchantInternalClient,
            TransactionTemplate capacityTransactionTemplate
    ) {
        this.cartMapper = cartMapper;
        this.productInternalClient = productInternalClient;
        this.merchantInternalClient = merchantInternalClient;
        this.capacityTransactionTemplate = capacityTransactionTemplate;
    }

    private static TransactionTemplate capacityTransactionTemplate(PlatformTransactionManager transactionManager) {
        Objects.requireNonNull(transactionManager, "PlatformTransactionManager is required for cart capacity guard");
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        // Keep the lock scope independent from any outer request transaction.
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template;
    }

    @Override
    public void addToCart(Long userId, CartAddDTO dto) {
        ProductDishSnapshotDTO dish = getDish(dto.getDishId());
        ProductDishSkuSnapshotDTO sku = requireSkuIfPresent(dish, dto.getSkuId());
        validateDishForAdd(dish, sku, dto.getQuantity());
        String specKey = buildSpecKey(dto, sku);

        Cart existing = findBySpecKey(userId, dto.getDishId(), specKey);
        if (existing != null) {
            mergeQuantity(existing, dish, sku, dto);
            return;
        }

        Cart cart = new Cart();
        cart.setUserId(userId);
        cart.setMerchantId(dish.getMerchantId());
        cart.setDishId(dish.getId());
        cart.setSkuId(dto.getSkuId());
        cart.setQuantity(dto.getQuantity());
        cart.setDishTags(resolveDishTags(dto.getDishTags(), sku));
        cart.setSpecKey(specKey);
        try {
            withCartCapacityLock(userId, () -> {
                // The preflight read above is advisory. Re-read after the
                // user lock so concurrent requests cannot both pass capacity.
                Cart concurrent = findBySpecKey(userId, dto.getDishId(), specKey);
                if (concurrent != null) {
                    mergeQuantity(concurrent, dish, sku, dto);
                    return null;
                }
                ensureCartCapacity(userId);
                cartMapper.insert(cart);
                return null;
            });
        } catch (DuplicateKeyException ex) {
            // 上面的存在性预检与这次 insert 之间还夹着两次远程调用，窗口足够大，
            // 「加入购物车」被双击就能让两个请求同时读到"不存在"，uk_user_dish_spec 挡下后者。
            // 收敛到对手刚建的那一行做数量合并：insert 前没有任何副作用（校验全是只读），
            // 语义上与预检命中已有行完全等价，不必回滚。未捕获时用户双击一次就吃到 500。
            Cart concurrent = findBySpecKey(userId, dto.getDishId(), specKey);
            if (concurrent == null) {
                throw ex;
            }
            mergeQuantity(concurrent, dish, sku, dto);
        }
    }

    private Cart findBySpecKey(Long userId, Long dishId, String specKey) {
        return cartMapper.selectOne(new LambdaQueryWrapper<Cart>()
                .eq(Cart::getUserId, userId)
                .eq(Cart::getDishId, dishId)
                .eq(Cart::getSpecKey, specKey));
    }

    private void mergeQuantity(Cart target, ProductDishSnapshotDTO dish, ProductDishSkuSnapshotDTO sku, CartAddDTO dto) {
        int newQuantity = target.getQuantity() + dto.getQuantity();
        if (availableStock(dish) == null || newQuantity > availableStock(dish)) {
            throw new BusinessException("加入后数量超过库存");
        }
        target.setQuantity(newQuantity);
        target.setSkuId(dto.getSkuId());
        target.setDishTags(resolveDishTags(dto.getDishTags(), sku));
        cartMapper.updateById(target);
    }

    @Override
    public List<CartVO> listCart(Long userId) {
        // Read one extra row so a legacy over-limit cart is rejected instead
        // of silently showing only an arbitrary 100-item prefix.
        List<Cart> carts = loadCartsForBrowse(userId, CartMapper.MAX_ITEMS_PER_USER + 1);
        if (carts.size() > CartMapper.MAX_ITEMS_PER_USER) {
            throw new BusinessException("购物车商品种类超过上限，请先删除部分商品");
        }
        if (carts.isEmpty()) {
            return List.of();
        }
        List<Long> dishIds = carts.stream().map(Cart::getDishId).distinct().toList();
        Map<Long, ProductDishSnapshotDTO> dishMap = getDishes(dishIds).stream()
                .collect(Collectors.toMap(ProductDishSnapshotDTO::getId, Function.identity(), (left, right) -> left));
        Map<Long, String> shopNameMap = loadShopNameMap(carts);
        return carts.stream()
                .map(cart -> toCartVO(cart, dishMap.get(cart.getDishId()), shopNameMap.get(cart.getMerchantId())))
                .filter(Objects::nonNull)
                .toList();
    }

    @Override
    public List<CartVO> listAssistantOrderCart(Long userId) {
        // Read one extra row so the assistant order flow can reject an
        // over-limit cart before any product/merchant fan-out occurs.
        List<Cart> carts = loadCartsForBrowse(userId, ASSISTANT_CART_LIMIT + 1);
        if (carts.size() > ASSISTANT_CART_LIMIT) {
            throw assistantError(AssistantBusinessErrorCode.CART_TOO_LARGE,
                    "购物车商品超过" + ASSISTANT_CART_LIMIT + "项，请先整理后再下单");
        }
        if (carts.isEmpty()) {
            return List.of();
        }
        List<Long> dishIds = carts.stream().map(Cart::getDishId).distinct().toList();
        Map<Long, ProductDishSnapshotDTO> dishMap = getDishes(dishIds).stream()
                .collect(Collectors.toMap(ProductDishSnapshotDTO::getId, Function.identity(), (left, right) -> left));
        Map<Long, String> shopNameMap = loadShopNameMap(carts);
        return carts.stream()
                .map(cart -> toAssistantOrderCartVO(
                        cart, dishMap.get(cart.getDishId()), shopNameMap.get(cart.getMerchantId())
                ))
                .toList();
    }

    @Override
    public void updateCartQuantity(Long userId, CartUpdateDTO dto) {
        Cart cart = requireOwnedCart(userId, dto.getId(), "无权操作该购物车商品");
        ProductDishSnapshotDTO dish = getDish(cart.getDishId());
        if (dish == null) {
            throw new BusinessException("菜品不存在");
        }
        requireSkuIfPresent(dish, cart.getSkuId());
        if (availableStock(dish) == null || dto.getQuantity() > availableStock(dish)) {
            throw new BusinessException("数量不能超过库存");
        }
        cart.setQuantity(dto.getQuantity());
        cartMapper.updateById(cart);
    }

    @Override
    public void deleteCartItem(Long userId, Long id) {
        requireOwnedCart(userId, id, "无权删除该购物车商品");
        cartMapper.deleteById(id);
    }

    @Override
    public void clearCart(Long userId) {
        cartMapper.delete(new LambdaQueryWrapper<Cart>().eq(Cart::getUserId, userId));
    }

    @Override
    public AssistantCartPreviewVO previewAssistantMutation(
            Long userId,
            AssistantCartPreviewRequest request
    ) {
        return switch (request.getOperation()) {
            case ADD -> previewAssistantAdd(userId, request);
            case UPDATE -> previewAssistantUpdate(userId, request);
            case REMOVE -> previewAssistantRemove(userId, request);
        };
    }

    @Override
    public AssistantCartMutationVO applyAssistantMutation(
            Long userId,
            AssistantCartMutationRequest request
    ) {
        return switch (request.getOperation()) {
            case ADD -> applyAssistantAdd(userId, request);
            case UPDATE -> applyAssistantUpdate(userId, request);
            case REMOVE -> applyAssistantRemove(userId, request);
        };
    }

    private AssistantCartPreviewVO previewAssistantAdd(
            Long userId,
            AssistantCartPreviewRequest request
    ) {
        requirePositive(request.getDishId(), "请选择要加入购物车的菜品");
        requirePositive(request.getQuantity(), "加购数量必须大于0");
        ProductDishSnapshotDTO dish = getDish(request.getDishId());
        ProductDishSkuSnapshotDTO sku = requireSkuIfPresent(dish, request.getSkuId());
        validateDishForAdd(dish, sku, request.getQuantity());
        rejectOtherMerchantCart(userId, dish.getMerchantId());

        String selectedSpecs = resolveDishTags(request.getSelectedSpecs(), sku);
        String specKey = buildSpecKey(request.getSkuId(), selectedSpecs);
        Cart existing = findBySpecKey(userId, request.getDishId(), specKey);
        if (existing == null) {
            ensureCartCapacity(userId);
        }
        int expected = existing == null ? 0 : existing.getQuantity();
        int target = addQuantities(expected, request.getQuantity());
        requireWithinStock(dish, target);
        return assistantPreview(
                request.getOperation(), existing, dish, sku,
                selectedSpecs, expected, target
        );
    }

    private AssistantCartPreviewVO previewAssistantUpdate(
            Long userId,
            AssistantCartPreviewRequest request
    ) {
        requirePositive(request.getCartItemId(), "请选择购物车商品");
        requirePositive(request.getQuantity(), "购物车数量必须大于0");
        Cart cart = requireOwnedCart(userId, request.getCartItemId(), "无权操作该购物车商品");
        ProductDishSnapshotDTO dish = getDish(cart.getDishId());
        if (dish == null) {
            throw new BusinessException("菜品不存在");
        }
        ProductDishSkuSnapshotDTO sku = requireSkuIfPresent(dish, cart.getSkuId());
        validateDishForAdd(dish, sku, request.getQuantity());
        return assistantPreview(
                request.getOperation(), cart, dish, sku,
                resolveDishTags(cart.getDishTags(), sku),
                cart.getQuantity(), request.getQuantity()
        );
    }

    private AssistantCartPreviewVO previewAssistantRemove(
            Long userId,
            AssistantCartPreviewRequest request
    ) {
        requirePositive(request.getCartItemId(), "请选择购物车商品");
        Cart cart = requireOwnedCart(userId, request.getCartItemId(), "无权删除该购物车商品");
        ProductDishSnapshotDTO dish = getDish(cart.getDishId());
        ProductDishSkuSnapshotDTO sku = dish == null ? null : resolveSku(dish, cart.getSkuId());
        return assistantPreview(
                request.getOperation(), cart, dish, sku,
                resolveDishTags(cart.getDishTags(), sku),
                cart.getQuantity(), 0
        );
    }

    private AssistantCartMutationVO applyAssistantAdd(
            Long userId,
            AssistantCartMutationRequest request
    ) {
        requirePositive(request.getDishId(), "菜品信息已失效，请重新选择");
        if (request.getTargetQuantity() <= request.getExpectedQuantity()) {
            throw new BusinessException(409, "加购目标数量无效，请重新确认");
        }
        ProductDishSnapshotDTO dish = getDish(request.getDishId());
        ProductDishSkuSnapshotDTO sku = requireSkuIfPresent(dish, request.getSkuId());
        validateDishForAdd(dish, sku, request.getTargetQuantity());
        rejectOtherMerchantCart(userId, dish.getMerchantId());

        String selectedSpecs = resolveDishTags(request.getSelectedSpecs(), sku);
        String specKey = buildSpecKey(request.getSkuId(), selectedSpecs);
        Cart current = findBySpecKey(userId, request.getDishId(), specKey);
        if (current != null && current.getQuantity().equals(request.getTargetQuantity())) {
            return mutationResult(request, current.getId());
        }
        int currentQuantity = current == null ? 0 : current.getQuantity();
        if (currentQuantity != request.getExpectedQuantity()) {
            throw changedCart();
        }

        if (current != null) {
            int updated = cartMapper.updateQuantityIfExpected(
                    current.getId(), userId,
                    request.getExpectedQuantity(), request.getTargetQuantity()
            );
            if (updated != 1 && !hasTargetQuantity(current.getId(), userId, request.getTargetQuantity())) {
                throw changedCart();
            }
            return mutationResult(request, current.getId());
        }
        try {
            return withCartCapacityLock(userId, () -> {
                // Re-read inside the lock: another confirmation may have
                // inserted this spec after the preview/preflight read.
                Cart latest = findBySpecKey(userId, request.getDishId(), specKey);
                if (latest != null) {
                    if (latest.getQuantity().equals(request.getTargetQuantity())) {
                        return mutationResult(request, latest.getId());
                    }
                    throw changedCart();
                }

                ensureCartCapacity(userId);
                Cart inserted = new Cart();
                inserted.setUserId(userId);
                inserted.setMerchantId(dish.getMerchantId());
                inserted.setDishId(dish.getId());
                inserted.setSkuId(request.getSkuId());
                inserted.setQuantity(request.getTargetQuantity());
                inserted.setDishTags(selectedSpecs);
                inserted.setSpecKey(specKey);
                cartMapper.insert(inserted);
                return mutationResult(request, inserted.getId());
            });
        } catch (DuplicateKeyException ex) {
            Cart concurrent = findBySpecKey(userId, request.getDishId(), specKey);
            if (concurrent != null && concurrent.getQuantity().equals(request.getTargetQuantity())) {
                return mutationResult(request, concurrent.getId());
            }
            throw changedCart();
        }
    }

    private AssistantCartMutationVO applyAssistantUpdate(
            Long userId,
            AssistantCartMutationRequest request
    ) {
        requirePositive(request.getCartItemId(), "购物车商品信息已失效，请重新选择");
        requirePositive(request.getTargetQuantity(), "购物车目标数量必须大于0");
        Cart cart = requireOwnedCart(userId, request.getCartItemId(), "无权操作该购物车商品");
        requireCartIdentity(cart, request);
        if (cart.getQuantity().equals(request.getTargetQuantity())) {
            return mutationResult(request, cart.getId());
        }
        if (!cart.getQuantity().equals(request.getExpectedQuantity())) {
            throw changedCart();
        }
        ProductDishSnapshotDTO dish = getDish(cart.getDishId());
        ProductDishSkuSnapshotDTO sku = requireSkuIfPresent(dish, cart.getSkuId());
        validateDishForAdd(dish, sku, request.getTargetQuantity());
        int updated = cartMapper.updateQuantityIfExpected(
                cart.getId(), userId,
                request.getExpectedQuantity(), request.getTargetQuantity()
        );
        if (updated != 1 && !hasTargetQuantity(cart.getId(), userId, request.getTargetQuantity())) {
            throw changedCart();
        }
        return mutationResult(request, cart.getId());
    }

    private AssistantCartMutationVO applyAssistantRemove(
            Long userId,
            AssistantCartMutationRequest request
    ) {
        requirePositive(request.getCartItemId(), "购物车商品信息已失效，请重新选择");
        if (request.getTargetQuantity() != 0) {
            throw new BusinessException(409, "删除购物车商品的目标数量无效");
        }
        Cart cart = cartMapper.selectById(request.getCartItemId());
        if (cart == null) {
            return mutationResult(request, request.getCartItemId());
        }
        if (!userId.equals(cart.getUserId())) {
            throw new BusinessException(403, "无权删除该购物车商品");
        }
        requireCartIdentity(cart, request);
        if (!cart.getQuantity().equals(request.getExpectedQuantity())) {
            throw changedCart();
        }
        int deleted = cartMapper.deleteIfExpected(
                cart.getId(), userId, request.getExpectedQuantity()
        );
        if (deleted != 1 && cartMapper.selectById(cart.getId()) != null) {
            throw changedCart();
        }
        return mutationResult(request, cart.getId());
    }

    private AssistantCartPreviewVO assistantPreview(
            com.foodorder.order.constant.AssistantCartOperation operation,
            Cart cart,
            ProductDishSnapshotDTO dish,
            ProductDishSkuSnapshotDTO sku,
            String selectedSpecs,
            Integer expected,
            Integer target
    ) {
        Long merchantId = dish == null ? cart.getMerchantId() : dish.getMerchantId();
        Long dishId = dish == null ? cart.getDishId() : dish.getId();
        Long skuId = cart == null ? (sku == null ? null : sku.getSkuId()) : cart.getSkuId();
        return new AssistantCartPreviewVO(
                operation,
                cart == null ? null : cart.getId(),
                dishId,
                skuId,
                merchantId,
                loadShopName(merchantId),
                dish == null ? "已失效菜品" : dish.getName(),
                selectedSpecs,
                dish == null ? null : resolvePrice(dish, sku),
                dish == null ? null : availableStock(dish),
                expected,
                target
        );
    }

    private AssistantCartMutationVO mutationResult(
            AssistantCartMutationRequest request,
            Long cartItemId
    ) {
        return new AssistantCartMutationVO(
                request.getActionId(), request.getOperation(), cartItemId,
                request.getTargetQuantity(), "SUCCEEDED"
        );
    }

    private void rejectOtherMerchantCart(Long userId, Long merchantId) {
        Integer exists = cartMapper.existsOtherMerchantCart(userId, merchantId);
        if (exists != null && exists > 0) {
            throw new BusinessException(409, "购物车已有其他商家的商品，请先前往购物车处理");
        }
    }

    private void ensureCartCapacity(Long userId) {
        List<Cart> carts = cartMapper.selectByUserIdLimited(userId, CartMapper.MAX_ITEMS_PER_USER + 1);
        if (carts != null && carts.size() >= CartMapper.MAX_ITEMS_PER_USER) {
            throw new BusinessException("购物车商品种类已达上限，请先删除部分商品");
        }
    }

    /**
     * Serialize only the database admission section. Remote product/merchant
     * calls must remain outside this transaction to avoid holding a DB
     * connection while downstream services are slow.
     */
    private <T> T withCartCapacityLock(Long userId, Supplier<T> action) {
        if (capacityTransactionTemplate == null) {
            // Directly constructed unit-test fixtures have no transaction
            // manager; the Spring application always uses the guarded path.
            return action.get();
        }
        return capacityTransactionTemplate.execute(status -> {
            cartMapper.ensureCapacityLockRow(userId);
            if (cartMapper.lockCapacityRowForUpdate(userId) == null) {
                throw new BusinessException(503, "购物车容量保护暂时不可用，请稍后重试");
            }
            return action.get();
        });
    }

    private List<Cart> loadCartsForBrowse(Long userId, int limit) {
        List<Cart> carts = cartMapper.selectByUserIdLimited(userId, limit);
        return carts == null ? List.of() : carts;
    }

    private void requireCartIdentity(Cart cart, AssistantCartMutationRequest request) {
        if (request.getDishId() != null && !request.getDishId().equals(cart.getDishId())) {
            throw changedCart();
        }
        if (request.getSkuId() != null && !request.getSkuId().equals(cart.getSkuId())) {
            throw changedCart();
        }
    }

    private boolean hasTargetQuantity(Long cartItemId, Long userId, Integer targetQuantity) {
        Cart current = cartMapper.selectById(cartItemId);
        return current != null
                && userId.equals(current.getUserId())
                && targetQuantity.equals(current.getQuantity());
    }

    private int addQuantities(int current, int increment) {
        try {
            return Math.addExact(current, increment);
        } catch (ArithmeticException ex) {
            throw new BusinessException("购物车数量过大");
        }
    }

    private void requireWithinStock(ProductDishSnapshotDTO dish, int quantity) {
        if (availableStock(dish) == null || quantity > availableStock(dish)) {
            throw new BusinessException("加入后数量超过库存");
        }
    }

    private void requirePositive(Number value, String message) {
        if (value == null || value.longValue() <= 0) {
            throw new BusinessException(message);
        }
    }

    private BusinessException changedCart() {
        return new BusinessException(409, "购物车已变化，请重新预览并确认");
    }

    private Cart requireOwnedCart(Long userId, Long id, String unauthorizedMessage) {
        Cart cart = cartMapper.selectById(id);
        if (cart == null) {
            throw new BusinessException("购物车商品不存在");
        }
        if (!userId.equals(cart.getUserId())) {
            throw new BusinessException(unauthorizedMessage);
        }
        return cart;
    }

    private void validateDishForAdd(ProductDishSnapshotDTO dish, ProductDishSkuSnapshotDTO sku, Integer quantity) {
        if (dish == null) {
            throw new BusinessException("菜品不存在");
        }
        if (dish.getStatus() == null || dish.getStatus() != 1) {
            throw new BusinessException("菜品已下架");
        }
        Integer stock = availableStock(dish);
        if (stock == null || stock < quantity) {
            throw new BusinessException("库存不足");
        }
    }

    private String buildSpecKey(CartAddDTO dto, ProductDishSkuSnapshotDTO sku) {
        return buildSpecKey(sku == null ? null : sku.getSkuId(), dto.getDishTags());
    }

    private String buildSpecKey(Long skuId, String dishTags) {
        if (skuId != null) {
            return SKU_SPEC_KEY_PREFIX + skuId;
        }
        if (dishTags == null || dishTags.isBlank()) {
            return DEFAULT_SPEC_KEY;
        }
        return dishTags.trim();
    }

    private ProductDishSnapshotDTO getDish(Long dishId) {
        return getDishes(List.of(dishId)).stream().findFirst().orElse(null);
    }

    private List<ProductDishSnapshotDTO> getDishes(List<Long> dishIds) {
        Result<List<ProductDishSnapshotDTO>> result = productInternalClient.listDishes(dishIds);
        return result == null || result.getData() == null ? List.of() : result.getData();
    }

    private Map<Long, String> loadShopNameMap(List<Cart> carts) {
        List<Long> merchantIds = carts.stream()
                .map(Cart::getMerchantId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (merchantIds.isEmpty()) {
            return Map.of();
        }
        Result<List<MerchantSummaryDTO>> result = merchantInternalClient.listMerchantSummaries(merchantIds);
        List<MerchantSummaryDTO> summaries = result == null || result.getData() == null ? List.of() : result.getData();
        // toMap 不接受 null value：商家查不到或店名为空时跳过，展示侧拿到 null 与原行为一致
        return summaries.stream()
                .filter(summary -> summary.getId() != null && summary.getShopName() != null)
                .collect(Collectors.toMap(MerchantSummaryDTO::getId, MerchantSummaryDTO::getShopName, (left, right) -> left));
    }

    private String loadShopName(Long merchantId) {
        Result<MerchantSummaryDTO> result = merchantInternalClient.getMerchantSummary(merchantId);
        MerchantSummaryDTO summary = result == null ? null : result.getData();
        return summary == null ? null : summary.getShopName();
    }

    private CartVO toCartVO(Cart cart, ProductDishSnapshotDTO dish, String shopName) {
        if (dish == null) {
            return null;
        }
        ProductDishSkuSnapshotDTO sku = resolveSku(dish, cart.getSkuId());
        if (cart.getSkuId() != null && sku == null) {
            return null;
        }
        CartVO vo = new CartVO();
        vo.setId(cart.getId());
        vo.setDishId(cart.getDishId());
        vo.setSkuId(cart.getSkuId());
        vo.setMerchantId(cart.getMerchantId());
        vo.setDishName(dish.getName());
        vo.setDishImage(dish.getImage());
        vo.setPrice(resolvePrice(dish, sku));
        vo.setQuantity(cart.getQuantity());
        vo.setStock(availableStock(dish));
        vo.setShopName(shopName);
        vo.setDishTags(resolveDishTags(cart.getDishTags(), sku));
        return vo;
    }

    private CartVO toAssistantOrderCartVO(Cart cart, ProductDishSnapshotDTO dish, String shopName) {
        if (dish == null || dish.getStatus() == null || dish.getStatus() != 1) {
            throw assistantError(AssistantBusinessErrorCode.DISH_UNAVAILABLE, "购物车中存在已下架或不存在的菜品");
        }
        ProductDishSkuSnapshotDTO sku = resolveSku(dish, cart.getSkuId());
        if (cart.getSkuId() != null && (sku == null || sku.getStatus() == null || sku.getStatus() != 1)) {
            throw assistantError(AssistantBusinessErrorCode.SKU_UNAVAILABLE, "购物车中存在已下架或不存在的规格");
        }
        Integer stock = availableStock(dish);
        if (stock == null || cart.getQuantity() == null || cart.getQuantity() > stock) {
            throw assistantError(AssistantBusinessErrorCode.OUT_OF_STOCK, "购物车中存在库存不足的菜品");
        }
        return toCartVO(cart, dish, shopName);
    }

    private BusinessException assistantError(AssistantBusinessErrorCode code, String message) {
        return new BusinessException(code.getCode(), message);
    }

    private ProductDishSkuSnapshotDTO requireSkuIfPresent(ProductDishSnapshotDTO dish, Long skuId) {
        if (skuId == null) {
            boolean hasActiveSku = dish != null
                    && dish.getSkus() != null
                    && dish.getSkus().stream()
                    .anyMatch(item -> item != null && Integer.valueOf(1).equals(item.getStatus()));
            if (hasActiveSku) {
                throw new BusinessException("请选择菜品规格");
            }
            return null;
        }
        ProductDishSkuSnapshotDTO sku = resolveSku(dish, skuId);
        if (sku == null || sku.getStatus() == null || sku.getStatus() != 1) {
            throw new BusinessException("SKU不存在或已下架");
        }
        return sku;
    }

    private ProductDishSkuSnapshotDTO resolveSku(ProductDishSnapshotDTO dish, Long skuId) {
        if (dish == null || skuId == null || dish.getSkus() == null) {
            return null;
        }
        return dish.getSkus().stream()
                .filter(item -> Objects.equals(item.getSkuId(), skuId))
                .findFirst()
                .orElse(null);
    }

    private Integer availableStock(ProductDishSnapshotDTO dish) {
        return dish.getStock();
    }

    private BigDecimal resolvePrice(ProductDishSnapshotDTO dish, ProductDishSkuSnapshotDTO sku) {
        return sku == null ? dish.getPrice() : sku.getPrice();
    }

    private String resolveDishTags(String clientDishTags, ProductDishSkuSnapshotDTO sku) {
        if (sku != null) {
            return sku.getSkuName();
        }
        return clientDishTags;
    }
}
