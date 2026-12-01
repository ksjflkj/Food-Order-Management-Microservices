package com.foodorder.merchant.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.merchant.config.MerchantOwnerQueryProperties;
import com.foodorder.merchant.entity.Merchant;
import com.foodorder.merchant.mapper.MerchantMapper;
import com.foodorder.merchant.service.InternalMerchantService;
import com.foodorder.merchant.service.MerchantSummaryCache;
import com.foodorder.merchant.vo.AssistantMerchantVO;
import com.foodorder.merchant.vo.MerchantSummaryVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.util.StringUtils;

@Service
public class InternalMerchantServiceImpl implements InternalMerchantService {
    private static final int STATUS_ACTIVE = 1;
    /** 店名搜索返回的商家 ID 上限，防止短关键词把无界 ID 列表交给调用方拼 IN 子句。 */
    private static final int SHOP_NAME_SEARCH_LIMIT = 200;

    private final MerchantMapper merchantMapper;
    private final MerchantSummaryCache summaryCache;
    private final MerchantOwnerQueryProperties ownerQueryProperties;

    public InternalMerchantServiceImpl(MerchantMapper merchantMapper) {
        this(merchantMapper, null, new MerchantOwnerQueryProperties(100));
    }

    // 摘要缓存作为可空依赖：既有单测用上面的单参构造器，缓存行为可整体关闭
    @Autowired
    public InternalMerchantServiceImpl(
            MerchantMapper merchantMapper,
            MerchantSummaryCache summaryCache,
            MerchantOwnerQueryProperties ownerQueryProperties
    ) {
        this.merchantMapper = merchantMapper;
        this.summaryCache = summaryCache;
        this.ownerQueryProperties = ownerQueryProperties == null
                ? new MerchantOwnerQueryProperties(100) : ownerQueryProperties;
    }

    public InternalMerchantServiceImpl(MerchantMapper merchantMapper, MerchantSummaryCache summaryCache) {
        this(merchantMapper, summaryCache, new MerchantOwnerQueryProperties(100));
    }

    @Override
    public List<Long> listActiveMerchantIdsByOwner(Long userId) {
        int responseLimit = ownerQueryProperties.responseLimit();
        List<Long> merchantIds = safeList(merchantMapper.selectActiveIdsByOwnerPage(userId, 0L, responseLimit + 1));
        rejectLegacyOverflow(merchantIds, responseLimit);
        return merchantIds;
    }

    @Override
    public List<Long> listActiveMerchantIdsByOwnerPage(Long userId, Long afterId, Integer limit) {
        int safeLimit = requirePageLimit(limit);
        return safeList(merchantMapper.selectActiveIdsByOwnerPage(userId, requireAfterId(afterId), safeLimit));
    }

    @Override
    public List<Merchant> listActiveMerchantsByOwner(Long userId) {
        int responseLimit = ownerQueryProperties.responseLimit();
        List<Merchant> merchants = safeList(merchantMapper.selectActiveOwnerMerchantsPage(
                userId, 0L, responseLimit + 1
        ));
        rejectLegacyOverflow(merchants, responseLimit);
        return merchants;
    }

    @Override
    public List<Merchant> listActiveMerchantsByOwnerPage(Long userId, Long afterId, Integer limit) {
        int safeLimit = requirePageLimit(limit);
        return safeList(merchantMapper.selectActiveOwnerMerchantsPage(
                userId, requireAfterId(afterId), safeLimit
        ));
    }

    private long requireAfterId(Long afterId) {
        long value = afterId == null ? 0L : afterId;
        if (value < 0) {
            throw new BusinessException(400, "afterId不能小于0");
        }
        return value;
    }

    private int requirePageLimit(Integer limit) {
        int value = limit == null ? ownerQueryProperties.responseLimit() : limit;
        if (value < 1 || value > ownerQueryProperties.responseLimit()) {
            throw new BusinessException(400,
                    "查询数量必须在1到" + ownerQueryProperties.responseLimit() + "之间");
        }
        return value;
    }

    private <T> List<T> safeList(List<T> values) {
        return values == null ? List.of() : values;
    }

    private void rejectLegacyOverflow(List<?> values, int responseLimit) {
        if (values.size() > responseLimit) {
            throw new BusinessException(413, "名下门店数量超过单次查询上限，请使用分页接口");
        }
    }

    @Override
    public MerchantSummaryVO getMerchantSummary(Long merchantId) {
        if (summaryCache != null) {
            MerchantSummaryCache.Lookup lookup = summaryCache.loadAll(List.of(merchantId)).get(merchantId);
            if (lookup instanceof MerchantSummaryCache.Lookup.Hit hit) {
                return hit.merchant();
            }
            if (lookup instanceof MerchantSummaryCache.Lookup.Absent) {
                throw new BusinessException("商家不存在");
            }
        }
        Merchant merchant = merchantMapper.selectById(merchantId);
        if (merchant == null) {
            if (summaryCache != null) {
                summaryCache.storeMissing(List.of(merchantId));
            }
            throw new BusinessException("商家不存在");
        }
        MerchantSummaryVO vo = toSummary(merchant);
        if (summaryCache != null) {
            summaryCache.store(Map.of(merchantId, vo));
        }
        return vo;
    }

    @Override
    public List<MerchantSummaryVO> listMerchantSummaries(List<Long> merchantIds) {
        if (merchantIds == null || merchantIds.isEmpty()) {
            return List.of();
        }
        List<Long> ids = normalizeSummaryIds(merchantIds);
        // 批量 cache-aside：命中的直接用，墓碑确认不存在的跳过，只有 Miss 才回源
        Map<Long, MerchantSummaryCache.Lookup> cached =
                summaryCache == null ? Map.of() : summaryCache.loadAll(ids);
        Map<Long, MerchantSummaryVO> result = new LinkedHashMap<>();
        List<Long> pending = new ArrayList<>();
        for (Long id : ids) {
            MerchantSummaryCache.Lookup lookup = cached.get(id);
            if (lookup instanceof MerchantSummaryCache.Lookup.Hit hit) {
                result.put(id, hit.merchant());
            } else if (!(lookup instanceof MerchantSummaryCache.Lookup.Absent)) {
                pending.add(id);
            }
        }
        if (!pending.isEmpty()) {
            List<Merchant> merchants = merchantMapper.selectSummariesByIds(pending);
            if (merchants == null) {
                merchants = List.of();
            }
            Map<Long, MerchantSummaryVO> backfill = new LinkedHashMap<>();
            Set<Long> found = new HashSet<>();
            for (Merchant merchant : merchants) {
                found.add(merchant.getId());
                MerchantSummaryVO vo = toSummary(merchant);
                backfill.put(merchant.getId(), vo);
                result.put(merchant.getId(), vo);
            }
            if (summaryCache != null) {
                if (!backfill.isEmpty()) {
                    summaryCache.store(backfill);
                }
                List<Long> missing = pending.stream().filter(id -> !found.contains(id)).toList();
                if (!missing.isEmpty()) {
                    summaryCache.storeMissing(missing);
                }
            }
        }
        return List.copyOf(result.values());
    }

    private List<Long> normalizeSummaryIds(List<Long> merchantIds) {
        if (merchantIds.size() > MAX_SUMMARY_BATCH_SIZE) {
            throw new BusinessException("商家ID数量不能超过" + MAX_SUMMARY_BATCH_SIZE);
        }
        if (merchantIds.stream().anyMatch(id -> id == null || id <= 0)) {
            throw new BusinessException("商家ID必须为正数");
        }
        return List.copyOf(new LinkedHashSet<>(merchantIds));
    }

    private MerchantSummaryVO toSummary(Merchant merchant) {
        MerchantSummaryVO vo = new MerchantSummaryVO();
        vo.setId(merchant.getId());
        vo.setUserId(merchant.getUserId());
        vo.setShopName(merchant.getShopName());
        vo.setShopLogo(merchant.getShopLogo());
        return vo;
    }

    /**
     * 按店名查商家 ID，供 review-service 的店名筛选用。
     *
     * <p>不过滤 status：调用方是管理端筛选，需要能查到停用/待审商家的历史评价，
     * 按状态过滤会让这些评价从后台凭空消失。
     *
     * <p>结果封顶 {@link #SHOP_NAME_SEARCH_LIMIT}：返回值会被拼进 {@code IN} 子句，
     * 无上界时一个单字搜索就能把全部商家 ID 交给下游拼 SQL。
     */
    @Override
    public List<Long> findMerchantIdsByShopName(String shopName) {
        if (!StringUtils.hasText(shopName)) {
            return List.of();
        }
        return merchantMapper.selectList(new LambdaQueryWrapper<Merchant>()
                        .select(Merchant::getId)
                        .like(Merchant::getShopName, shopName.trim())
                        .orderByAsc(Merchant::getId)
                        .last("LIMIT " + SHOP_NAME_SEARCH_LIMIT))
                .stream()
                .map(Merchant::getId)
                .filter(id -> id != null)
                .toList();
    }

    @Override
    public List<AssistantMerchantVO> searchForAssistant(String keyword, Integer limit) {
        int safeLimit = Math.max(1, Math.min(limit == null ? 5 : limit, 10));
        Page<Merchant> page = new Page<>(1, safeLimit, false);
        LambdaQueryWrapper<Merchant> query = new LambdaQueryWrapper<Merchant>()
                .eq(Merchant::getStatus, STATUS_ACTIVE);
        if (StringUtils.hasText(keyword)) {
            query.like(Merchant::getShopName, keyword.trim());
        }
        query.orderByDesc(Merchant::getIsOpen)
                .orderByDesc(Merchant::getRating)
                .orderByDesc(Merchant::getCreateTime);
        merchantMapper.selectPage(page, query);
        return page.getRecords().stream().map(this::toAssistantView).toList();
    }

    @Override
    public AssistantMerchantVO getForAssistant(Long merchantId) {
        Merchant merchant = merchantMapper.selectById(merchantId);
        if (merchant == null || !Integer.valueOf(STATUS_ACTIVE).equals(merchant.getStatus())) {
            throw new BusinessException("商家不存在或已下线");
        }
        return toAssistantView(merchant);
    }

    @Override
    public boolean isActiveMerchantOwner(Long userId, Long merchantId) {
        return merchantMapper.selectCount(new LambdaQueryWrapper<Merchant>()
                .eq(Merchant::getId, merchantId)
                .eq(Merchant::getUserId, userId)
                .eq(Merchant::getStatus, STATUS_ACTIVE)) > 0;
    }

    @Override
    public void updateRating(Long merchantId, BigDecimal rating) {
        // 只更新 rating 列，不回写整行：评分刷新与商家/管理员改店铺信息是两条独立的并发路径，
        // 整行 updateById 会把这里读到的旧快照一并写回，覆盖期间对营业状态、店名等字段的修改。
        if (merchantMapper.updateRatingById(merchantId, rating) <= 0) {
            throw new BusinessException("商家不存在");
        }
    }

    private AssistantMerchantVO toAssistantView(Merchant merchant) {
        AssistantMerchantVO view = new AssistantMerchantVO();
        view.setId(merchant.getId());
        view.setShopName(merchant.getShopName());
        view.setShopLogo(merchant.getShopLogo());
        view.setDescription(merchant.getDescription());
        view.setIsOpen(merchant.getIsOpen());
        view.setRating(merchant.getRating());
        return view;
    }
}
