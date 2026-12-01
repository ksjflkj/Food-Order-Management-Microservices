package com.foodorder.marketing.controller;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.marketing.service.CouponService;
import com.foodorder.marketing.vo.MerchantPromotionSummaryVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/marketing/merchant")
public class MarketingSummaryController {
    private final CouponService couponService;

    public MarketingSummaryController(CouponService couponService) {
        this.couponService = couponService;
    }

    @GetMapping("/{merchantId}/summary")
    public Result<MerchantPromotionSummaryVO> summary(@PathVariable Long merchantId) {
        Map<Long, MerchantPromotionSummaryVO> summaries = couponService.summarizeMerchantPromotions(List.of(merchantId));
        return Result.success(summaries.getOrDefault(merchantId, new MerchantPromotionSummaryVO(merchantId, List.of(), 0, 0)));
    }

    @GetMapping("/summary")
    public Result<Map<Long, MerchantPromotionSummaryVO>> batchSummary(@RequestParam("merchantIds") String merchantIds) {
        List<String> rawIds = Arrays.stream(String.valueOf(merchantIds).split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .limit(CouponService.MAX_PROMOTION_SUMMARY_MERCHANTS + 1L)
                .toList();
        if (rawIds.size() > CouponService.MAX_PROMOTION_SUMMARY_MERCHANTS) {
            throw new BusinessException("商家ID数量不能超过" + CouponService.MAX_PROMOTION_SUMMARY_MERCHANTS);
        }
        List<Long> ids = rawIds.stream()
                .map(this::parseMerchantId)
                .distinct()
                .toList();
        return Result.success(couponService.summarizeMerchantPromotions(ids));
    }

    private Long parseMerchantId(String value) {
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException e) {
            throw new BusinessException("商家ID参数非法");
        }
    }
}
