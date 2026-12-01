package com.foodorder.merchant.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.common.web.PageSupport;
import com.foodorder.merchant.client.UserInternalClient;
import com.foodorder.merchant.dto.AdminMerchantQueryDTO;
import com.foodorder.merchant.dto.MerchantAuditDTO;
import com.foodorder.merchant.dto.MerchantStatusDTO;
import com.foodorder.merchant.entity.Merchant;
import com.foodorder.merchant.mapper.MerchantMapper;
import com.foodorder.merchant.service.AdminMerchantService;
import com.foodorder.merchant.service.MerchantBrowseCache;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
@Slf4j
public class AdminMerchantServiceImpl implements AdminMerchantService {
    private static final int STATUS_APPROVED = 1;
    private static final int STATUS_DISABLED = 2;
    private static final int STATUS_REJECTED = 3;

    private final MerchantMapper merchantMapper;
    private final UserInternalClient userInternalClient;
    private final MerchantBrowseCache browseCache;

    public AdminMerchantServiceImpl(MerchantMapper merchantMapper, UserInternalClient userInternalClient) {
        this(merchantMapper, userInternalClient, null);
    }

    // 浏览缓存作为可空依赖：既有单测用上面的双参构造器，缓存行为可整体关闭
    @Autowired
    public AdminMerchantServiceImpl(
            MerchantMapper merchantMapper,
            UserInternalClient userInternalClient,
            MerchantBrowseCache browseCache) {
        this.merchantMapper = merchantMapper;
        this.userInternalClient = userInternalClient;
        this.browseCache = browseCache;
    }

    @Override
    public Page<Merchant> pageMerchants(AdminMerchantQueryDTO queryDTO) {
        Page<Merchant> page = new Page<>(PageSupport.current(queryDTO.getCurrent()), PageSupport.size(queryDTO.getSize()));
        LambdaQueryWrapper<Merchant> wrapper = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(queryDTO.getShopName())) {
            wrapper.like(Merchant::getShopName, queryDTO.getShopName());
        }
        if (queryDTO.getStatus() != null) {
            wrapper.eq(Merchant::getStatus, queryDTO.getStatus());
        }
        wrapper.orderByDesc(Merchant::getCreateTime);
        return merchantMapper.selectPage(page, wrapper);
    }

    @Override
    public void auditMerchant(MerchantAuditDTO dto) {
        if (dto.getStatus() != 1 && dto.getStatus() != 3) {
            throw new BusinessException("审核状态非法");
        }
        if (dto.getStatus() == STATUS_REJECTED && !StringUtils.hasText(dto.getRejectReason())) {
            throw new BusinessException("驳回理由不能为空");
        }

        Merchant merchant = requireMerchant(dto.getId());
        // 审核通过时先提升 owner 的登录角色为 MERCHANT，再落库商家状态：
        // 角色提升幂等，若远程失败则异常上抛、商家状态保持不变，管理员可重试，
        // 避免出现「商家已通过审核但登录角色仍是 USER、收不到商家通知」的历史缺陷。
        if (dto.getStatus() == STATUS_APPROVED) {
            promoteOwnerToMerchant(merchant.getUserId());
        }
        // 只 set 审核结果相关列，避免整行回写覆盖并发的评分更新等修改；
        // 条件带上读取时的状态，避免与并发审核/状态变更互相覆盖。
        Merchant auditUpdate = new Merchant();
        auditUpdate.setStatus(dto.getStatus());
        auditUpdate.setRejectReason(dto.getStatus() == STATUS_REJECTED
                ? dto.getRejectReason().trim()
                : null);
        if (dto.getStatus() == STATUS_APPROVED && merchant.getIsOpen() == null) {
            auditUpdate.setIsOpen(1);
        }
        int updated = merchantMapper.update(auditUpdate, new LambdaQueryWrapper<Merchant>()
                .eq(Merchant::getId, dto.getId())
                .eq(Merchant::getStatus, merchant.getStatus()));
        if (updated <= 0) {
            throw new BusinessException("商家状态已变更，请刷新后重试");
        }
        // 审核通过 = 店铺对用户端可见：失效详情缓存（顺带清掉此前探测留下的空值墓碑），
        // 让新店立刻可浏览；首页列表上榜延迟由 firstPageTtl 兜底
        if (browseCache != null && dto.getStatus() == STATUS_APPROVED) {
            browseCache.evictDetail(dto.getId());
        }
    }

    private void promoteOwnerToMerchant(Long ownerUserId) {
        if (ownerUserId == null) {
            throw new BusinessException("商家缺少归属用户，无法提升角色");
        }
        Result<String> result = userInternalClient.promoteToMerchant(ownerUserId);
        if (result == null || result.getCode() != 200) {
            String reason = result == null ? "无响应" : result.getMessage();
            log.warn("Promote owner to merchant role failed, userId={}, reason={}", ownerUserId, reason);
            throw new BusinessException("提升商家登录角色失败，请稍后重试");
        }
    }

    /**
     * 该接口只负责「已过审商家」的启用(1) ↔ 停用(2) 切换，不是审核入口。
     * 必须校验当前状态：否则管理员可对待审核(0)/已驳回(3)的商家直接置 status=1，
     * 绕过 auditMerchant 里的 promoteOwnerToMerchant —— 用户 JWT 角色仍是 USER，
     * 商家通知永远不可见（即历史「角色未提升」缺陷从侧门原样复现）。
     */
    @Override
    public void updateMerchantStatus(MerchantStatusDTO dto) {
        if (dto.getStatus() != STATUS_APPROVED && dto.getStatus() != STATUS_DISABLED) {
            throw new BusinessException("状态非法");
        }

        Merchant merchant = requireMerchant(dto.getId());
        if (!isApprovedOrDisabled(merchant.getStatus())) {
            throw new BusinessException("该商家尚未通过审核，请先走审核流程");
        }
        // 条件 UPDATE + 只 set 变更列：避免整行回写把并发的评分/营业状态等修改覆盖掉。
        Merchant statusUpdate = new Merchant();
        statusUpdate.setStatus(dto.getStatus());
        if (dto.getStatus() == STATUS_DISABLED) {
            statusUpdate.setIsOpen(0);
        }
        int updated = merchantMapper.update(statusUpdate, new LambdaQueryWrapper<Merchant>()
                .eq(Merchant::getId, dto.getId())
                .in(Merchant::getStatus, STATUS_APPROVED, STATUS_DISABLED));
        if (updated <= 0) {
            throw new BusinessException("商家状态已变更，请刷新后重试");
        }
    }

    private boolean isApprovedOrDisabled(Integer status) {
        return status != null && (status == STATUS_APPROVED || status == STATUS_DISABLED);
    }

    private Merchant requireMerchant(Long id) {
        Merchant merchant = merchantMapper.selectById(id);
        if (merchant == null) {
            throw new BusinessException("商家不存在");
        }
        return merchant;
    }
}
