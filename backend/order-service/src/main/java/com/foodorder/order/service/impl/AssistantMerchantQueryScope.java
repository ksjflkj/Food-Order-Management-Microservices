package com.foodorder.order.service.impl;

import com.foodorder.common.exception.BusinessException;

import java.util.ArrayList;
import java.util.List;

/** 助手各查询共用归属与分批边界，避免新报表漏掉店铺权限或生成无界 IN 条件。 */
final class AssistantMerchantQueryScope {
    private static final int MERCHANT_ID_BATCH_SIZE = 100;

    private final OrderRemoteGateway remoteGateway;

    AssistantMerchantQueryScope(OrderRemoteGateway remoteGateway) {
        this.remoteGateway = remoteGateway;
    }

    List<Long> resolve(Long merchantUserId, Long merchantId) {
        List<Long> ownedMerchantIds = remoteGateway.requireActiveMerchantIds(merchantUserId);
        if (merchantId != null && !ownedMerchantIds.contains(merchantId)) {
            throw new BusinessException(403, "无权查看该店铺订单");
        }
        return merchantId == null ? ownedMerchantIds : List.of(merchantId);
    }

    static Long normalizeMerchantId(Long merchantId) {
        if (merchantId != null && merchantId <= 0) {
            throw new BusinessException("商家ID必须大于0");
        }
        return merchantId;
    }

    static List<List<Long>> batches(List<Long> merchantIds) {
        List<List<Long>> batches = new ArrayList<>();
        for (int start = 0; start < merchantIds.size(); start += MERCHANT_ID_BATCH_SIZE) {
            batches.add(merchantIds.subList(start, Math.min(start + MERCHANT_ID_BATCH_SIZE, merchantIds.size())));
        }
        return batches;
    }
}
