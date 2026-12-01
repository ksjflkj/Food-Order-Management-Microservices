package com.foodorder.merchant.controller;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.merchant.dto.MerchantRatingUpdateDTO;
import com.foodorder.merchant.entity.Merchant;
import com.foodorder.merchant.service.InternalMerchantService;
import com.foodorder.merchant.vo.MerchantSummaryVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/internal/merchant")
public class InternalMerchantController {
    private final InternalMerchantService internalMerchantService;

    public InternalMerchantController(InternalMerchantService internalMerchantService) {
        this.internalMerchantService = internalMerchantService;
    }

    @GetMapping("/owner/{userId}/active-ids")
    public Result<List<Long>> listActiveMerchantIds(@PathVariable Long userId) {
        return Result.success(internalMerchantService.listActiveMerchantIdsByOwner(userId));
    }

    @GetMapping("/owner/{userId}/active-ids/page")
    public Result<List<Long>> pageActiveMerchantIds(
            @PathVariable Long userId,
            @RequestParam(defaultValue = "0") Long afterId,
            @RequestParam(defaultValue = "100") Integer limit
    ) {
        return Result.success(internalMerchantService.listActiveMerchantIdsByOwnerPage(userId, afterId, limit));
    }

    @GetMapping("/owner/{userId}/active")
    public Result<List<Merchant>> listActiveMerchants(@PathVariable Long userId) {
        return Result.success(internalMerchantService.listActiveMerchantsByOwner(userId));
    }

    @GetMapping("/owner/{userId}/active/page")
    public Result<List<Merchant>> pageActiveMerchants(
            @PathVariable Long userId,
            @RequestParam(defaultValue = "0") Long afterId,
            @RequestParam(defaultValue = "100") Integer limit
    ) {
        return Result.success(internalMerchantService.listActiveMerchantsByOwnerPage(userId, afterId, limit));
    }

    @GetMapping("/{merchantId}/summary")
    public Result<MerchantSummaryVO> summary(@PathVariable Long merchantId) {
        return Result.success(internalMerchantService.getMerchantSummary(merchantId));
    }

    @GetMapping("/summaries")
    public Result<List<MerchantSummaryVO>> summaries(@RequestParam("ids") List<Long> ids) {
        validateSummaryIds(ids);
        return Result.success(internalMerchantService.listMerchantSummaries(ids));
    }

    private void validateSummaryIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        if (ids.size() > InternalMerchantService.MAX_SUMMARY_BATCH_SIZE) {
            throw new BusinessException("商家ID数量不能超过" + InternalMerchantService.MAX_SUMMARY_BATCH_SIZE);
        }
        if (ids.stream().anyMatch(id -> id == null || id <= 0)) {
            throw new BusinessException("商家ID必须为正数");
        }
    }

    @GetMapping("/ids-by-name")
    public Result<List<Long>> idsByShopName(@RequestParam("shopName") String shopName) {
        return Result.success(internalMerchantService.findMerchantIdsByShopName(shopName));
    }

    @GetMapping("/{merchantId}/owner")
    public Result<Boolean> owner(@PathVariable Long merchantId, @RequestParam Long userId) {
        return Result.success(internalMerchantService.isActiveMerchantOwner(userId, merchantId));
    }

    @PostMapping("/{merchantId}/rating")
    public Result<String> updateRating(@PathVariable Long merchantId, @RequestBody MerchantRatingUpdateDTO dto) {
        internalMerchantService.updateRating(merchantId, dto.getRating());
        return Result.successMessage("商家评分已更新");
    }
}
