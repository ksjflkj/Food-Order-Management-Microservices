package com.foodorder.merchant.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.merchant.dto.BusinessRuleSaveDTO;
import com.foodorder.merchant.entity.Merchant;
import com.foodorder.merchant.entity.MerchantBusinessRule;
import com.foodorder.merchant.mapper.MerchantBusinessRuleMapper;
import com.foodorder.merchant.mapper.MerchantMapper;
import com.foodorder.merchant.service.MerchantBusinessRuleService;
import com.foodorder.merchant.vo.BusinessEligibilityVO;
import com.foodorder.merchant.vo.BusinessRuleVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.Objects;

@Service
public class MerchantBusinessRuleServiceImpl implements MerchantBusinessRuleService {
    private final MerchantMapper merchantMapper;
    private final MerchantBusinessRuleMapper ruleMapper;
    private final ObjectMapper json = new ObjectMapper();
    private final Clock clock;
    private final com.foodorder.merchant.config.MerchantSettlementProperties settlement;
    private final boolean settlementReady;

    @Autowired
    public MerchantBusinessRuleServiceImpl(
            MerchantMapper merchantMapper,
            MerchantBusinessRuleMapper ruleMapper,
            com.foodorder.merchant.config.MerchantSettlementProperties settlement,
            com.foodorder.merchant.config.MerchantSettlementCapabilities capabilities) {
        this(merchantMapper, ruleMapper, Clock.systemUTC(), settlement, capabilities.ready());
    }

    public MerchantBusinessRuleServiceImpl(
            MerchantMapper merchantMapper, MerchantBusinessRuleMapper ruleMapper) {
        this(merchantMapper, ruleMapper, Clock.systemUTC());
    }

    MerchantBusinessRuleServiceImpl(
            MerchantMapper merchantMapper, MerchantBusinessRuleMapper ruleMapper, Clock clock) {
        this(merchantMapper, ruleMapper, clock, null, false);
    }

    MerchantBusinessRuleServiceImpl(
            MerchantMapper merchantMapper,
            MerchantBusinessRuleMapper ruleMapper,
            Clock clock,
            com.foodorder.merchant.config.MerchantSettlementProperties settlement,
            boolean settlementReady) {
        this.merchantMapper = merchantMapper;
        this.ruleMapper = ruleMapper;
        this.clock = clock;
        this.settlement = settlement;
        this.settlementReady = settlementReady;
    }

    @Override
    public BusinessRuleVO getOwn(Long userId, Long merchantId) {
        requireOwner(merchantMapper.selectById(merchantId), userId);
        MerchantBusinessRule entity = ruleMapper.latest(merchantId);
        if (entity == null) {
            entity = new MerchantBusinessRule();
            entity.setMerchantId(merchantId);
            entity.setRuleVersion(0L);
        }
        return BusinessRuleVoMapper.INSTANCE.toVo(entity, read(entity));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public BusinessRuleVO save(Long userId, Long merchantId, BusinessRuleSaveDTO dto) {
        // 锁门店锚点，首次建规则和后续版本更新使用相同串行边界。
        Merchant merchant = ruleMapper.lockOwnedMerchant(merchantId, userId);
        requireOwner(merchant, userId);
        if (!Objects.equals(merchant.getStatus(), 1)) {
            throw new BusinessException("店铺审核通过后才能配置经营规则");
        }
        BusinessRulePolicy.validate(dto);
        MerchantBusinessRule latest = ruleMapper.latestForUpdate(merchantId);
        long version = latest == null ? 0 : latest.getRuleVersion();
        if (dto.getExpectedVersion() != version) {
            throw new BusinessException(409, "经营规则已更新，请重新加载后保存");
        }
        MerchantBusinessRule entity = new MerchantBusinessRule();
        entity.setMerchantId(merchantId);
        entity.setRuleVersion(version + 1);
        entity.setOperatorId(userId);
        entity.setConfiguration(write(dto));
        ruleMapper.insert(entity);
        return BusinessRuleVoMapper.INSTANCE.toVo(entity, dto);
    }

    @Override
    public BusinessEligibilityVO eligibility(
            Long merchantId, String mode, String areaCode, BigDecimal goodsAmount) {
        if (!"DELIVERY".equals(mode) && !"PICKUP".equals(mode)) {
            throw new BusinessException("履约方式无效");
        }
        BusinessRulePolicy.money(goodsAmount);
        Merchant merchant = merchantMapper.selectById(merchantId);
        if (merchant == null) {
            throw new BusinessException(404, "店铺不存在");
        }
        MerchantBusinessRule entity = ruleMapper.latest(merchantId);
        if (entity == null) {
            return new BusinessEligibilityVO(
                    merchantId, merchant.getShopName(), 0L, false, "店铺尚未配置经营规则", null, null, null);
        }
        BusinessRuleSaveDTO rule = read(entity);
        boolean delivery = "DELIVERY".equals(mode);
        BigDecimal minimum = delivery ? rule.getDeliveryMinimum() : rule.getPickupMinimum();
        String reason = null;
        if (!Objects.equals(merchant.getStatus(), 1)) {
            reason = "店铺尚未通过审核或已停用";
        } else if (!Objects.equals(merchant.getIsOpen(), 1)) {
            reason = "店铺暂时休息";
        } else if (!rule.getModes().contains(mode)) {
            reason = "店铺不支持该履约方式";
        } else if (!BusinessRulePolicy.isOpen(rule, clock.instant())) {
            reason = "当前不在营业时段";
        } else if (delivery
                && (areaCode == null || !rule.getServiceAreaCodes().contains(areaCode))) {
            reason = "收货地址不在配送范围内";
        } else if (goodsAmount.compareTo(minimum) < 0) {
            reason = "商品金额未达到起送门槛";
        }
        return new BusinessEligibilityVO(
                merchantId,
                merchant.getShopName(),
                entity.getRuleVersion(),
                reason == null,
                reason,
                delivery ? rule.getDeliveryFee() : BigDecimal.ZERO,
                minimum,
                rule.getTimezone(),
                settlementReady && settlement != null ? settlement.ruleFor(merchantId) : null);
    }

    private void requireOwner(Merchant merchant, Long userId) {
        if (userId == null || merchant == null || !userId.equals(merchant.getUserId())) {
            throw new BusinessException(403, "店铺不存在或无权操作");
        }
    }

    private BusinessRuleSaveDTO read(MerchantBusinessRule entity) {
        if (entity.getConfiguration() == null) {
            return null;
        }
        try {
            BusinessRuleSaveDTO dto =
                    json.readValue(entity.getConfiguration(), BusinessRuleSaveDTO.class);
            BusinessRulePolicy.validate(dto);
            return dto;
        } catch (JsonProcessingException | BusinessException ex) {
            throw new BusinessException(503, "经营规则暂不可用，请稍后重试");
        }
    }

    private String write(BusinessRuleSaveDTO dto) {
        try {
            return json.writeValueAsString(dto);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("经营规则序列化失败", ex);
        }
    }
}
