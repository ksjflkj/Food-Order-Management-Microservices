package com.foodorder.merchant.vo;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.time.OffsetDateTime;

public class MerchantWithdrawalPage extends Page<MerchantWithdrawVO> {
    private final OffsetDateTime queriedAt;

    public MerchantWithdrawalPage(long current, long size, long total, OffsetDateTime queriedAt) {
        super(current, size, total);
        this.queriedAt = queriedAt;
    }

    public OffsetDateTime getQueriedAt() {
        return queriedAt;
    }
}
