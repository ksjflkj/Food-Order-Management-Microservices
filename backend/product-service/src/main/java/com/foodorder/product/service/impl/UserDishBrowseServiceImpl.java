package com.foodorder.product.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.product.config.UserDishBrowseProperties;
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
import com.foodorder.product.service.UserDishBrowseService;
import com.foodorder.product.vo.DishSkuVO;
import com.foodorder.product.vo.DishSpecGroupVO;
import com.foodorder.product.vo.DishSpecOptionVO;
import com.foodorder.product.vo.UserDishListVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class UserDishBrowseServiceImpl implements UserDishBrowseService {
    private final DishMapper dishMapper;
    private final DishCategoryMapper dishCategoryMapper;
    private final DishSpecGroupMapper dishSpecGroupMapper;
    private final DishSpecOptionMapper dishSpecOptionMapper;
    private final DishSkuMapper dishSkuMapper;
    private final DishBrowseCache browseCache;
    private final UserDishBrowseProperties userDishBrowseProperties;

    public UserDishBrowseServiceImpl(DishMapper dishMapper, DishCategoryMapper dishCategoryMapper) {
        this(dishMapper, dishCategoryMapper, null, null, null, null,
                new UserDishBrowseProperties(100));
    }

    @Autowired
    public UserDishBrowseServiceImpl(
            DishMapper dishMapper,
            DishCategoryMapper dishCategoryMapper,
            DishSpecGroupMapper dishSpecGroupMapper,
            DishSpecOptionMapper dishSpecOptionMapper,
            DishSkuMapper dishSkuMapper,
            DishBrowseCache browseCache,
            UserDishBrowseProperties userDishBrowseProperties
    ) {
        this.dishMapper = dishMapper;
        this.dishCategoryMapper = dishCategoryMapper;
        this.dishSpecGroupMapper = dishSpecGroupMapper;
        this.dishSpecOptionMapper = dishSpecOptionMapper;
        this.dishSkuMapper = dishSkuMapper;
        this.browseCache = browseCache;
        this.userDishBrowseProperties = userDishBrowseProperties == null
                ? new UserDishBrowseProperties(100)
                : userDishBrowseProperties;
    }

    // Kept for existing unit tests and direct callers that do not use Spring.
    public UserDishBrowseServiceImpl(
            DishMapper dishMapper,
            DishCategoryMapper dishCategoryMapper,
            DishSpecGroupMapper dishSpecGroupMapper,
            DishSpecOptionMapper dishSpecOptionMapper,
            DishSkuMapper dishSkuMapper,
            DishBrowseCache browseCache
    ) {
        this(dishMapper, dishCategoryMapper, dishSpecGroupMapper, dishSpecOptionMapper,
                dishSkuMapper, browseCache, new UserDishBrowseProperties(100));
    }

    @Override
    public List<UserDishListVO> listMerchantDishes(Long merchantId) {
        // 菜单浏览是全站最高频读路径（多条 SQL 组装），cache-aside 短缓存；
        // 缓存未命中/关闭/故障时回源 DB 并回填，行为与无缓存一致。
        if (browseCache != null) {
            DishBrowseCache.MenuLookup lookup = browseCache.loadMenu(merchantId);
            if (lookup instanceof DishBrowseCache.MenuLookup.Hit hit) {
                return hit.dishes();
            }
        }
        List<UserDishListVO> dishes = assembleMerchantDishes(merchantId);
        if (browseCache != null) {
            browseCache.storeMenu(merchantId, dishes);
        }
        return dishes;
    }

    private List<UserDishListVO> assembleMerchantDishes(Long merchantId) {
        List<Dish> dishList = safeList(dishMapper.selectUserMenuDishes(
                merchantId, userDishBrowseProperties.publicLimit()));
        Map<Long, String> categoryMap = loadCategoryMap(dishList);
        SpecViewData specViewData = loadSpecViewData(dishList.stream().map(Dish::getId).toList());

        return dishList.stream()
                .map(dish -> toUserDishListVO(dish, categoryMap, specViewData))
                .collect(Collectors.toList());
    }

    @Override
    public List<UserDishListVO> searchDishes(
            String keyword,
            Long merchantId,
            Long categoryId,
            Integer limit
    ) {
        int safeLimit = Math.max(1, Math.min(limit == null ? 5 : limit, 10));
        Page<Dish> page = new Page<>(1, safeLimit, false);
        LambdaQueryWrapper<Dish> query = new LambdaQueryWrapper<Dish>()
                .eq(Dish::getStatus, 1);
        if (StringUtils.hasText(keyword)) {
            query.like(Dish::getName, keyword.trim());
        }
        if (merchantId != null) {
            query.eq(Dish::getMerchantId, merchantId);
        }
        if (categoryId != null) {
            query.eq(Dish::getCategoryId, categoryId);
        }
        query.orderByDesc(Dish::getSales).orderByDesc(Dish::getCreateTime);
        dishMapper.selectPage(page, query);
        List<Dish> dishes = page.getRecords();
        Map<Long, String> categoryMap = loadCategoryMap(dishes);
        SpecViewData specViewData = loadSpecViewData(dishes.stream().map(Dish::getId).toList());
        return dishes.stream()
                .map(dish -> toUserDishListVO(dish, categoryMap, specViewData))
                .toList();
    }

    @Override
    public UserDishListVO getDishDetail(Long dishId) {
        if (browseCache != null) {
            DishBrowseCache.DishLookup lookup = browseCache.loadDish(dishId);
            if (lookup instanceof DishBrowseCache.DishLookup.Hit hit) {
                return hit.dish();
            }
            // 墓碑命中：空值也缓存（短 TTL），恶意遍历 dishId 不再每次打到 DB。
            if (lookup instanceof DishBrowseCache.DishLookup.Absent) {
                throw new BusinessException("菜品不存在或已下架");
            }
        }
        Dish dish = dishMapper.selectById(dishId);
        if (dish == null || !Integer.valueOf(1).equals(dish.getStatus())) {
            if (browseCache != null) {
                browseCache.storeMissingDish(dishId);
            }
            throw new BusinessException("菜品不存在或已下架");
        }
        Map<Long, String> categoryMap = loadCategoryMap(List.of(dish));
        SpecViewData specViewData = loadSpecViewData(List.of(dishId));
        UserDishListVO vo = toUserDishListVO(dish, categoryMap, specViewData);
        if (browseCache != null) {
            browseCache.storeDish(dishId, vo);
        }
        return vo;
    }

    private UserDishListVO toUserDishListVO(Dish dish, Map<Long, String> categoryMap, SpecViewData specViewData) {
        Long categoryId = dish.getCategoryId();
        UserDishListVO vo = new UserDishListVO(
                dish.getId(),
                categoryId,
                categoryId != null ? categoryMap.get(categoryId) : null,
                dish.getName(),
                dish.getImage(),
                dish.getPrice(),
                dish.getOriginalPrice(),
                dish.getDescription(),
                dish.getSales(),
                dish.getStock()
        );
        vo.setMerchantId(dish.getMerchantId());
        vo.setSpecGroups(mapSpecGroups(dish.getId(), specViewData));
        vo.setSkus(mapSkus(dish.getId(), specViewData));
        return vo;
    }

    private Map<Long, String> loadCategoryMap(List<Dish> dishes) {
        List<Long> categoryIds = dishes.stream()
                .map(Dish::getCategoryId)
                .filter(id -> id != null)
                .distinct()
                .toList();
        if (categoryIds.isEmpty()) {
            return Map.of();
        }
        return safeList(dishCategoryMapper.selectNamesByIds(categoryIds)).stream()
                .collect(Collectors.toMap(DishCategory::getId, DishCategory::getName));
    }

    private SpecViewData loadSpecViewData(List<Long> dishIds) {
        if (dishIds == null || dishIds.isEmpty() || dishSpecGroupMapper == null || dishSpecOptionMapper == null || dishSkuMapper == null) {
            return new SpecViewData(Map.of(), Map.of(), Map.of());
        }
        List<DishSpecGroup> groups = safeList(dishSpecGroupMapper.selectByDishIds(dishIds));
        List<DishSpecOption> options = safeList(dishSpecOptionMapper.selectByDishIds(dishIds));
        List<DishSku> skus = safeList(dishSkuMapper.selectActiveByDishIds(dishIds));
        return new SpecViewData(
                groups.stream().collect(Collectors.groupingBy(DishSpecGroup::getDishId)),
                options.stream().collect(Collectors.groupingBy(DishSpecOption::getGroupId)),
                skus.stream().collect(Collectors.groupingBy(DishSku::getDishId))
        );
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
        DishSkuVO vo = new DishSkuVO();
        vo.setSkuId(sku.getId());
        vo.setSkuKey(sku.getSkuKey());
        vo.setSkuName(sku.getSkuName());
        vo.setPrice(sku.getPrice());
        vo.setOriginalPrice(sku.getOriginalPrice());
        vo.setStatus(sku.getStatus());
        return vo;
    }

    private <T> List<T> safeList(List<T> values) {
        return values == null ? List.of() : values;
    }

    private record SpecViewData(
            Map<Long, List<DishSpecGroup>> groupsByDish,
            Map<Long, List<DishSpecOption>> optionsByGroup,
            Map<Long, List<DishSku>> skusByDish
    ) {
    }
}
