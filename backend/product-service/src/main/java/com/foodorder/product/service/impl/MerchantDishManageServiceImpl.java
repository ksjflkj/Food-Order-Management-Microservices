package com.foodorder.product.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.common.web.PageSupport;
import com.foodorder.product.client.MerchantInternalClient;
import com.foodorder.product.config.DishLimitProperties;
import com.foodorder.product.dto.DishCategorySaveDTO;
import com.foodorder.product.dto.DishQueryDTO;
import com.foodorder.product.dto.DishSaveDTO;
import com.foodorder.product.dto.DishSkuSaveDTO;
import com.foodorder.product.dto.DishSpecGroupSaveDTO;
import com.foodorder.product.dto.DishSpecOptionSaveDTO;
import com.foodorder.product.dto.DishStatusDTO;
import com.foodorder.product.entity.Dish;
import com.foodorder.product.entity.DishCategory;
import com.foodorder.product.entity.DishSku;
import com.foodorder.product.entity.DishSpecGroup;
import com.foodorder.product.entity.DishSpecOption;
import com.foodorder.product.mapper.DishCategoryMapper;
import com.foodorder.product.mapper.DishMapper;
import com.foodorder.product.mapper.DishSkuMapper;
import com.foodorder.product.mapper.DishSpecGroupMapper;
import com.foodorder.product.mapper.DishSpecOptionMapper;
import com.foodorder.product.service.DishBrowseCache;
import com.foodorder.product.service.MerchantDishManageService;
import com.foodorder.product.vo.DishSkuVO;
import com.foodorder.product.vo.DishSpecGroupVO;
import com.foodorder.product.vo.DishSpecOptionVO;
import com.foodorder.product.vo.MerchantDishVO;
import com.foodorder.product.vo.MerchantOptionVO;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class MerchantDishManageServiceImpl implements MerchantDishManageService {
    private static final int DISH_STATUS_ON_SALE = 1;
    private static final int DEFAULT_SALES = 0;
    private static final int DEFAULT_STOCK = 0;

    private final DishMapper dishMapper;
    private final DishCategoryMapper dishCategoryMapper;
    private final DishSpecGroupMapper dishSpecGroupMapper;
    private final DishSpecOptionMapper dishSpecOptionMapper;
    private final DishSkuMapper dishSkuMapper;
    private final MerchantInternalClient merchantInternalClient;
    private final DishBrowseCache browseCache;
    private final DishLimitProperties limits;

    public MerchantDishManageServiceImpl(
            DishMapper dishMapper,
            DishCategoryMapper dishCategoryMapper,
            DishSpecGroupMapper dishSpecGroupMapper,
            DishSpecOptionMapper dishSpecOptionMapper,
            DishSkuMapper dishSkuMapper,
            MerchantInternalClient merchantInternalClient,
            DishBrowseCache browseCache
    ) {
        this(dishMapper, dishCategoryMapper, dishSpecGroupMapper, dishSpecOptionMapper, dishSkuMapper,
                merchantInternalClient, browseCache, DishLimitProperties.defaults());
    }

    @Autowired
    public MerchantDishManageServiceImpl(
            DishMapper dishMapper, DishCategoryMapper dishCategoryMapper,
            DishSpecGroupMapper dishSpecGroupMapper, DishSpecOptionMapper dishSpecOptionMapper,
            DishSkuMapper dishSkuMapper, MerchantInternalClient merchantInternalClient,
            DishBrowseCache browseCache, DishLimitProperties limits) {
        this.dishMapper = dishMapper;
        this.dishCategoryMapper = dishCategoryMapper;
        this.dishSpecGroupMapper = dishSpecGroupMapper;
        this.dishSpecOptionMapper = dishSpecOptionMapper;
        this.dishSkuMapper = dishSkuMapper;
        this.merchantInternalClient = merchantInternalClient;
        this.browseCache = browseCache;
        this.limits = limits;
    }

    @Override
    public List<Long> listManageableMerchantIds(Long userId) {
        return requireRemoteList(merchantInternalClient.listActiveMerchantIds(userId));
    }

    @Override
    public List<MerchantOptionVO> listManageableMerchants(Long userId) {
        return requireRemoteList(merchantInternalClient.listActiveMerchants(userId));
    }

    /**
     * 取出 merchant-service 返回的归属列表，调用失败时抛 503 而不是当成空列表。
     *
     * <p>原先失败也返回 {@code List.of()}，紧接着 {@link #requireOwnMerchant} 就会抛
     * 「店铺不存在或无权操作」—— merchant-service 宕机被伪装成一个权限错误：
     * 商家看到的是「你没有这家店」，排障的人跟着去查归属数据，而真正的原因是下游不可用。
     * 二者必须可区分：无权是 400 且重试无用，下游故障是 503 且重试可能成功。
     *
     * <p>code=200 但 data 为 null 也算故障：该接口正常返回的是列表（无店铺时为空列表），
     * null 意味着序列化异常或下游行为不符合约定，不该被当成「这个用户没有店铺」。
     */
    private <T> List<T> requireRemoteList(Result<List<T>> result) {
        if (result != null && result.getCode() == 413) {
            throw BusinessException.fromResult(result, "名下门店数量超过分页收集上限");
        }
        if (result == null || result.getCode() != 200 || result.getData() == null) {
            throw new BusinessException(503, "店铺服务暂时不可用，请稍后重试");
        }
        return result.getData();
    }

    @Override
    public Page<MerchantDishVO> pageDishes(Long userId, DishQueryDTO query) {
        DishQueryDTO safeQuery = query == null ? new DishQueryDTO() : query;
        List<Long> merchantIds = resolveMerchantIdsForQuery(userId, safeQuery.getMerchantId());
        Page<Dish> page = new Page<>(PageSupport.current(safeQuery.getCurrent()), PageSupport.size(safeQuery.getSize()));

        if (merchantIds.isEmpty()) {
            return new Page<>(page.getCurrent(), page.getSize(), 0);
        }

        LambdaQueryWrapper<Dish> wrapper = new LambdaQueryWrapper<>();
        if (merchantIds.size() == 1) {
            wrapper.eq(Dish::getMerchantId, merchantIds.get(0));
        } else {
            wrapper.in(Dish::getMerchantId, merchantIds);
        }
        if (StringUtils.hasText(safeQuery.getName())) {
            wrapper.like(Dish::getName, safeQuery.getName());
        }
        if (safeQuery.getStatus() != null) {
            wrapper.eq(Dish::getStatus, safeQuery.getStatus());
        }
        wrapper.orderByDesc(Dish::getCreateTime).orderByDesc(Dish::getId);

        dishMapper.selectPage(page, wrapper);
        Page<MerchantDishVO> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        voPage.setRecords(mapDishes(page.getRecords()));
        return voPage;
    }

    @Override
    public List<MerchantDishVO> listDishes(Long userId, Long merchantId, Integer status) {
        requireOwnMerchant(userId, merchantId);
        LambdaQueryWrapper<Dish> wrapper = new LambdaQueryWrapper<Dish>()
                .eq(Dish::getMerchantId, merchantId)
                .orderByDesc(Dish::getCreateTime)
                .orderByDesc(Dish::getId);
        if (status != null) {
            wrapper.eq(Dish::getStatus, status);
        }
        return mapDishes(dishMapper.selectList(wrapper));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveDish(Long userId, DishSaveDTO dto) {
        requireDishTargetMerchant(userId, dto);
        validateDishPayload(dto);

        if (dto.getId() == null) {
            Dish dish = new Dish();
            copyDishFields(dto, dish);
            dish.setStatus(DISH_STATUS_ON_SALE);
            dish.setSales(DEFAULT_SALES);
            dish.setStock(dto.getStock() == null ? DEFAULT_STOCK : dto.getStock());
            dish.setPackagingFee(dto.getPackagingFee() == null ? BigDecimal.ZERO : dto.getPackagingFee());
            dish.setPriceVersion(1L);
            dishMapper.insert(dish);
            insertDishSpecs(dish.getId(), dto);
            browseCache.evictMenu(dto.getMerchantId());
            return;
        }

        Dish existing = dishMapper.selectById(dto.getId());
        if (existing == null || !Objects.equals(existing.getMerchantId(), dto.getMerchantId())) {
            throw new BusinessException("菜品不存在或无权操作");
        }
        requireOwnMerchant(userId, existing.getMerchantId());
        // 只更新商家可编辑的展示字段，显式排除 stock/sales：
        // `DishSaveDTO.stock` 标了 @NotNull，商家每次编辑都会带上页面上读到的旧库存值，
        // 整行回写会把期间已被订单原子扣减的库存「复活」→ 超卖，同时把 sales 回滚。
        dishMapper.update(null, new LambdaUpdateWrapper<Dish>()
                .eq(Dish::getId, existing.getId())
                .eq(Dish::getMerchantId, existing.getMerchantId())
                .set(Dish::getCategoryId, dto.getCategoryId())
                .set(Dish::getName, dto.getName())
                .set(Dish::getImage, dto.getImage())
                .set(Dish::getPrice, dto.getPrice())
                // 老客户端未传包装费时保留现值；版本在 SQL 内递增，避免并发编辑丢失递增。
                .set(dto.getPackagingFee() != null, Dish::getPackagingFee, dto.getPackagingFee())
                .setSql("price_version = price_version + 1")
                .set(Dish::getOriginalPrice, dto.getOriginalPrice())
                .set(Dish::getDescription, dto.getDescription()));
        // 库存单独走增量原子 UPDATE：把商家「把库存从 A 改成 B」的意图转成 B-A 的增量，
        // 这样并发扣减不会被覆盖（读到 10 改成 20 == 加 10，期间卖掉 2 的结果是 18 而不是 20）。
        applyStockAdjustment(existing, dto.getStock());
        replaceDishSpecsIfPresent(existing.getId(), dto);
        browseCache.evictDish(existing.getMerchantId(), existing.getId());
    }

    private void applyStockAdjustment(Dish existing, Integer targetStock) {
        if (targetStock == null) {
            return;
        }
        int currentStock = existing.getStock() == null ? 0 : existing.getStock();
        int delta = targetStock - currentStock;
        if (delta == 0) {
            return;
        }
        // 用不动 sales 的专用增量 SQL：deductStockIfEnough/restoreStockById 会同时改 sales
        // （它们服务于下单/回补语义），商家手工调库存不应影响销量统计。
        int updated = dishMapper.adjustStockByDelta(existing.getId(), delta);
        if (updated <= 0) {
            // 仅在调减且余量不足时发生（SQL 带 stock + delta >= 0 栅栏），说明期间已被订单占用。
            throw new BusinessException("库存不足，可能已有订单占用，请刷新后重试");
        }
    }

    @Override
    public void updateDishStatus(Long userId, DishStatusDTO dto) {
        if (dto == null || dto.getId() == null || dto.getStatus() == null) {
            throw new BusinessException("菜品不存在或无权操作");
        }
        Dish existing = dishMapper.selectById(dto.getId());
        if (existing == null) {
            throw new BusinessException("菜品不存在或无权操作");
        }
        requireOwnMerchant(userId, existing.getMerchantId());
        // 上下架也会使报价失效；列级更新继续保护并发库存和销量。
        dishMapper.update(null, new LambdaUpdateWrapper<Dish>()
                .eq(Dish::getId, existing.getId())
                .set(Dish::getStatus, dto.getStatus())
                .setSql("price_version = price_version + 1"));
        browseCache.evictDish(existing.getMerchantId(), existing.getId());
    }

    @Override
    public List<DishCategory> listCategories(Long userId, Long merchantId) {
        requireOwnMerchant(userId, merchantId);
        return safeResult(dishCategoryMapper.selectByMerchantId(merchantId));
    }

    @Override
    public void saveCategory(Long userId, DishCategorySaveDTO dto) {
        if (dto == null || dto.getMerchantId() == null || !StringUtils.hasText(dto.getName())) {
            throw new BusinessException("分类名称不能为空");
        }
        requireOwnMerchant(userId, dto.getMerchantId());

        if (dto.getId() == null) {
            DishCategory category = new DishCategory();
            copyCategoryFields(dto, category);
            dishCategoryMapper.insert(category);
            browseCache.evictMenu(dto.getMerchantId());
            return;
        }

        DishCategory existing = dishCategoryMapper.selectById(dto.getId());
        if (existing == null || !Objects.equals(existing.getMerchantId(), dto.getMerchantId())) {
            throw new BusinessException("分类不存在或无权操作");
        }
        requireOwnMerchant(userId, existing.getMerchantId());
        copyCategoryFields(dto, existing);
        dishCategoryMapper.updateById(existing);
        browseCache.evictMenu(existing.getMerchantId());
    }

    @Override
    public void deleteCategory(Long userId, Long id) {
        if (id == null) {
            throw new BusinessException("分类不存在或无权操作");
        }
        DishCategory existing = dishCategoryMapper.selectById(id);
        if (existing == null) {
            throw new BusinessException("分类不存在或无权操作");
        }
        requireOwnMerchant(userId, existing.getMerchantId());
        dishCategoryMapper.deleteById(id);
        browseCache.evictMenu(existing.getMerchantId());
    }

    private List<Long> resolveMerchantIdsForQuery(Long userId, Long merchantId) {
        if (merchantId != null) {
            requireOwnMerchant(userId, merchantId);
            return List.of(merchantId);
        }
        return listManageableMerchantIds(userId);
    }

    private void requireOwnMerchant(Long userId, Long merchantId) {
        if (merchantId == null || !listManageableMerchantIds(userId).contains(merchantId)) {
            throw new BusinessException("店铺不存在或无权操作");
        }
    }

    private List<MerchantDishVO> mapDishes(List<Dish> dishes) {
        if (CollectionUtils.isEmpty(dishes)) {
            return List.of();
        }
        List<Long> categoryIds = dishes.stream()
                .map(Dish::getCategoryId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, String> categoryMap = categoryIds.isEmpty()
                ? Map.of()
                : safeResult(dishCategoryMapper.selectNamesByIds(categoryIds))
                        .stream()
                        .collect(Collectors.toMap(DishCategory::getId, DishCategory::getName, (left, right) -> left));
        List<Long> dishIds = dishes.stream().map(Dish::getId).toList();
        SpecViewData specViewData = loadSpecViewData(dishIds);
        return dishes.stream()
                .map(dish -> toMerchantDishVO(dish, categoryMap, specViewData))
                .toList();
    }

    private MerchantDishVO toMerchantDishVO(Dish dish, Map<Long, String> categoryMap, SpecViewData specViewData) {
        MerchantDishVO vo = ProductVoMapper.INSTANCE.toMerchantDishVO(dish);
        vo.setCategoryName(dish.getCategoryId() == null ? null : categoryMap.get(dish.getCategoryId()));
        vo.setSpecGroups(mapSpecGroups(dish.getId(), specViewData));
        vo.setSkus(mapSkus(dish.getId(), specViewData));
        return vo;
    }

    private void validateDishPayload(DishSaveDTO dto) {
        if (!StringUtils.hasText(dto.getName())) {
            throw new BusinessException("菜品名称不能为空");
        }
        if (dto.getPrice() == null) {
            throw new BusinessException("菜品价格不能为空");
        }
        if (dto.getStock() != null && (dto.getStock() < 0 || dto.getStock() > limits.maxStock())) {
            throw new BusinessException("库存必须在0到" + limits.maxStock() + "之间");
        }
        validatePackagingFee(dto.getPackagingFee());
        if (dto.getSkus() != null) {
            dto.getSkus().stream().filter(Objects::nonNull)
                    .forEach(sku -> validatePackagingFee(sku.getPackagingFee()));
        }
        validateSpecSizes(dto);
        requireDistinctSkuKeys(dto.getSkus());
    }

    private void validatePackagingFee(BigDecimal fee) {
        if (fee != null && (fee.signum() < 0 || fee.scale() > 2
                || fee.compareTo(new BigDecimal("99999999.99")) > 0)) {
            throw new BusinessException("包装费必须为非负金额且最多8位整数和2位小数");
        }
    }

    private void validateSpecSizes(DishSaveDTO dto) {
        if (dto.getSpecGroups() != null
                && dto.getSpecGroups().size() > DishSaveDTO.MAX_SPEC_GROUPS) {
            throw new BusinessException("规格组数量不能超过20个");
        }
        if (dto.getSpecGroups() != null) {
            for (DishSpecGroupSaveDTO group : dto.getSpecGroups()) {
                if (group != null && group.getOptions() != null
                        && group.getOptions().size() > DishSpecGroupSaveDTO.MAX_OPTIONS) {
                    throw new BusinessException("每个规格组的选项不能超过50个");
                }
            }
        }
        if (dto.getSkus() != null && dto.getSkus().size() > DishSaveDTO.MAX_SKUS) {
            throw new BusinessException("SKU数量不能超过200个");
        }
    }

    /**
     * 拒绝同一次提交里重复的 skuKey。
     *
     * <p>{@code insertSkus} 直接遍历商家提交的列表逐条 insert，重复的 skuKey 会撞
     * {@code uk_dish_sku_key (dish_id, sku_key)} 抛 DuplicateKeyException → 500。
     * 这里【不能】像并发冲突那样"收敛到对手行"：冲突的两条来自同一个请求，
     * 没有"对手"可收敛，是请求本身畸形（前端规格组合去重出了问题），必须前置拒绝。
     *
     * <p>跳过 skuKey/skuName 为空的条目，与 {@code insertSkus} 的跳过规则保持一致——
     * 那些条目根本不会落库，不该因为它们判定重复。
     */
    private void requireDistinctSkuKeys(List<DishSkuSaveDTO> skus) {
        Set<String> seen = new HashSet<>();
        for (DishSkuSaveDTO skuDto : safeList(skus)) {
            if (skuDto == null || !StringUtils.hasText(skuDto.getSkuKey()) || !StringUtils.hasText(skuDto.getSkuName())) {
                continue;
            }
            if (!seen.add(skuDto.getSkuKey().trim())) {
                throw new BusinessException("存在重复的规格组合：" + skuDto.getSkuKey().trim());
            }
        }
    }

    private void requireDishTargetMerchant(Long userId, DishSaveDTO dto) {
        if (dto == null || dto.getMerchantId() == null) {
            throw new BusinessException("店铺不存在或无权操作");
        }
        requireOwnMerchant(userId, dto.getMerchantId());
    }

    private void copyDishFields(DishSaveDTO dto, Dish dish) {
        ProductVoMapper.INSTANCE.copyDishFields(dto, dish);
    }

    private void insertDishSpecs(Long dishId, DishSaveDTO dto) {
        insertSpecGroups(dishId, safeList(dto.getSpecGroups()));
        insertSkus(dishId, safeList(dto.getSkus()));
    }

    private void replaceDishSpecsIfPresent(Long dishId, DishSaveDTO dto) {
        if (dto.getSpecGroups() != null) {
            dishSpecOptionMapper.delete(new LambdaQueryWrapper<DishSpecOption>().eq(DishSpecOption::getDishId, dishId));
            dishSpecGroupMapper.delete(new LambdaQueryWrapper<DishSpecGroup>().eq(DishSpecGroup::getDishId, dishId));
            insertSpecGroups(dishId, dto.getSpecGroups());
        }
        if (dto.getSkus() != null) {
            dishSkuMapper.delete(new LambdaQueryWrapper<DishSku>().eq(DishSku::getDishId, dishId));
            insertSkus(dishId, dto.getSkus());
        }
    }

    private void insertSpecGroups(Long dishId, List<DishSpecGroupSaveDTO> groups) {
        int groupIndex = 0;
        for (DishSpecGroupSaveDTO groupDto : groups) {
            if (groupDto == null || !StringUtils.hasText(groupDto.getName())) {
                continue;
            }
            DishSpecGroup group = new DishSpecGroup();
            group.setDishId(dishId);
            group.setName(groupDto.getName().trim());
            group.setSortOrder(groupDto.getSortOrder() == null ? groupIndex : groupDto.getSortOrder());
            dishSpecGroupMapper.insert(group);
            insertSpecOptions(dishId, group.getId(), safeList(groupDto.getOptions()));
            groupIndex++;
        }
    }

    private void insertSpecOptions(Long dishId, Long groupId, List<DishSpecOptionSaveDTO> options) {
        int optionIndex = 0;
        for (DishSpecOptionSaveDTO optionDto : options) {
            if (optionDto == null || !StringUtils.hasText(optionDto.getName())) {
                continue;
            }
            DishSpecOption option = new DishSpecOption();
            option.setDishId(dishId);
            option.setGroupId(groupId);
            option.setName(optionDto.getName().trim());
            option.setSortOrder(optionDto.getSortOrder() == null ? optionIndex : optionDto.getSortOrder());
            dishSpecOptionMapper.insert(option);
            optionIndex++;
        }
    }

    private void insertSkus(Long dishId, List<DishSkuSaveDTO> skus) {
        for (DishSkuSaveDTO skuDto : skus) {
            if (skuDto == null || !StringUtils.hasText(skuDto.getSkuKey()) || !StringUtils.hasText(skuDto.getSkuName())) {
                continue;
            }
            DishSku sku = new DishSku();
            sku.setDishId(dishId);
            sku.setSkuKey(skuDto.getSkuKey().trim());
            sku.setSkuName(skuDto.getSkuName().trim());
            sku.setPrice(skuDto.getPrice());
            sku.setPackagingFee(skuDto.getPackagingFee());
            sku.setOriginalPrice(skuDto.getOriginalPrice());
            sku.setStatus(skuDto.getStatus() == null ? DISH_STATUS_ON_SALE : skuDto.getStatus());
            dishSkuMapper.insert(sku);
        }
    }

    private SpecViewData loadSpecViewData(List<Long> dishIds) {
        if (dishIds == null || dishIds.isEmpty()) {
            return new SpecViewData(Map.of(), Map.of(), Map.of());
        }
        List<DishSpecGroup> groups = safeResult(dishSpecGroupMapper.selectByDishIds(dishIds));
        List<DishSpecOption> options = safeResult(dishSpecOptionMapper.selectByDishIds(dishIds));
        List<DishSku> skus = safeResult(dishSkuMapper.selectByDishIds(dishIds));
        Map<Long, List<DishSpecGroup>> groupsByDish = groups.stream()
                .collect(Collectors.groupingBy(DishSpecGroup::getDishId));
        Map<Long, List<DishSpecOption>> optionsByGroup = options.stream()
                .collect(Collectors.groupingBy(DishSpecOption::getGroupId));
        Map<Long, List<DishSku>> skusByDish = skus.stream()
                .collect(Collectors.groupingBy(DishSku::getDishId));
        return new SpecViewData(groupsByDish, optionsByGroup, skusByDish);
    }

    private List<DishSpecGroupVO> mapSpecGroups(Long dishId, SpecViewData specViewData) {
        return specViewData.groupsByDish().getOrDefault(dishId, List.of()).stream()
                .map(group -> {
                    DishSpecGroupVO vo = new DishSpecGroupVO();
                    vo.setId(group.getId());
                    vo.setName(group.getName());
                    vo.setSortOrder(group.getSortOrder());
                    vo.setOptions(specViewData.optionsByGroup().getOrDefault(group.getId(), List.of()).stream()
                            .map(this::toOptionVO)
                            .toList());
                    return vo;
                })
                .toList();
    }

    private DishSpecOptionVO toOptionVO(DishSpecOption option) {
        DishSpecOptionVO vo = new DishSpecOptionVO();
        vo.setId(option.getId());
        vo.setName(option.getName());
        vo.setSortOrder(option.getSortOrder());
        return vo;
    }

    private List<DishSkuVO> mapSkus(Long dishId, SpecViewData specViewData) {
        return specViewData.skusByDish().getOrDefault(dishId, List.of()).stream()
                .map(this::toSkuVO)
                .toList();
    }

    private DishSkuVO toSkuVO(DishSku sku) {
        return ProductVoMapper.INSTANCE.toSkuVO(sku);
    }

    private <T> List<T> safeList(List<T> values) {
        return values == null ? List.of() : values;
    }

    private <T> List<T> safeResult(List<T> values) {
        return values == null ? new ArrayList<>() : values;
    }

    private record SpecViewData(
            Map<Long, List<DishSpecGroup>> groupsByDish,
            Map<Long, List<DishSpecOption>> optionsByGroup,
            Map<Long, List<DishSku>> skusByDish
    ) {
    }

    private void copyCategoryFields(DishCategorySaveDTO dto, DishCategory category) {
        category.setMerchantId(dto.getMerchantId());
        category.setName(dto.getName());
        category.setSortOrder(dto.getSortOrder() == null ? 0 : dto.getSortOrder());
    }

}
