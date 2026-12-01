package com.foodorder.merchant.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.web.PageSupport;
import com.foodorder.merchant.dto.UserMerchantQueryDTO;
import com.foodorder.merchant.entity.Merchant;
import com.foodorder.merchant.mapper.MerchantMapper;
import com.foodorder.merchant.service.MerchantBrowseCache;
import com.foodorder.merchant.service.UserBrowseService;
import com.foodorder.merchant.vo.UserMerchantDetailVO;
import com.foodorder.merchant.vo.UserMerchantVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class UserBrowseServiceImpl implements UserBrowseService {
    private static final long FIRST_PAGE_CURRENT = 1L;
    private static final long FIRST_PAGE_SIZE = 10L;

    private final MerchantMapper merchantMapper;
    private final MerchantBrowseCache browseCache;

    public UserBrowseServiceImpl(MerchantMapper merchantMapper) {
        this(merchantMapper, null);
    }

    // 浏览缓存作为可空依赖：既有单测用上面的单参构造器，缓存行为可整体关闭
    @Autowired
    public UserBrowseServiceImpl(MerchantMapper merchantMapper, MerchantBrowseCache browseCache) {
        this.merchantMapper = merchantMapper;
        this.browseCache = browseCache;
    }

    @Override
    public Page<UserMerchantVO> pageMerchants(UserMerchantQueryDTO queryDTO) {
        // 只有「无筛选首页」才值得缓存：带店名模糊搜索的参数组合无限，缓存会失效意义
        long current = PageSupport.current(queryDTO.getCurrent());
        long size = PageSupport.size(queryDTO.getSize());
        boolean firstPageDefault = current == FIRST_PAGE_CURRENT
                && size == FIRST_PAGE_SIZE
                && !StringUtils.hasText(queryDTO.getShopName());
        if (browseCache != null && firstPageDefault) {
            MerchantBrowseCache.FirstPageLookup lookup = browseCache.loadFirstPage();
            if (lookup instanceof MerchantBrowseCache.FirstPageLookup.Hit hit) {
                Page<UserMerchantVO> voPage = new Page<>(FIRST_PAGE_CURRENT, FIRST_PAGE_SIZE,
                        hit.page().total());
                voPage.setRecords(hit.page().records());
                return voPage;
            }
        }
        Page<Merchant> page = new Page<>(current, size);
        LambdaQueryWrapper<Merchant> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Merchant::getStatus, 1);
        if (StringUtils.hasText(queryDTO.getShopName())) {
            wrapper.like(Merchant::getShopName, queryDTO.getShopName());
        }
        wrapper.orderByDesc(Merchant::getIsOpen)
                .orderByDesc(Merchant::getRating)
                .orderByDesc(Merchant::getCreateTime);

        merchantMapper.selectPage(page, wrapper);

        Page<UserMerchantVO> voPage = new Page<>(page.getCurrent(), page.getSize(), page.getTotal());
        List<UserMerchantVO> voList = page.getRecords().stream()
                .map(this::toUserMerchantVO)
                .collect(Collectors.toList());
        voPage.setRecords(voList);
        if (browseCache != null && firstPageDefault) {
            browseCache.storeFirstPage(new MerchantBrowseCache.FirstPage(page.getTotal(), voList));
        }
        return voPage;
    }

    @Override
    public UserMerchantDetailVO getMerchantDetail(Long merchantId) {
        if (browseCache != null) {
            MerchantBrowseCache.DetailLookup lookup = browseCache.loadDetail(merchantId);
            if (lookup instanceof MerchantBrowseCache.DetailLookup.Hit hit) {
                return hit.detail();
            }
            if (lookup instanceof MerchantBrowseCache.DetailLookup.Absent) {
                throw new BusinessException("商家不存在或已下线");
            }
        }
        Merchant merchant = merchantMapper.selectById(merchantId);
        if (merchant == null || merchant.getStatus() == null || merchant.getStatus() != 1) {
            if (browseCache != null) {
                browseCache.storeMissingDetail(merchantId);
            }
            throw new BusinessException("商家不存在或已下线");
        }
        UserMerchantDetailVO detail = MerchantVoMapper.INSTANCE.toDetail(merchant);
        if (browseCache != null) {
            browseCache.storeDetail(merchantId, detail);
        }
        return detail;
    }

    private UserMerchantVO toUserMerchantVO(Merchant merchant) {
        UserMerchantVO vo = new UserMerchantVO();
        vo.setId(merchant.getId());
        vo.setShopName(merchant.getShopName());
        vo.setShopLogo(merchant.getShopLogo());
        vo.setAddress(merchant.getAddress());
        vo.setDescription(merchant.getDescription());
        vo.setIsOpen(merchant.getIsOpen());
        vo.setRating(merchant.getRating());
        return vo;
    }
}
