package com.foodorder.merchant.controller;

import com.foodorder.common.result.Result;
import com.foodorder.merchant.service.impl.MerchantChatService;
import com.foodorder.merchant.vo.MerchantContactVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class InternalMerchantContactController {
    private final MerchantChatService chats;

    public InternalMerchantContactController(MerchantChatService chats) {
        this.chats = chats;
    }

    @GetMapping("/internal/merchant/{id}/contact")
    public Result<MerchantContactVO> contact(@PathVariable long id) {
        return Result.success(chats.contact(id));
    }

    @GetMapping("/internal/merchant/chat/pickup-evidence")
    public Result<com.foodorder.merchant.vo.PickupChatEvidenceVO> pickupEvidence(
            @RequestParam long actorId,
            @RequestParam String actorType,
            @RequestParam long orderId,
            @RequestParam long merchantId,
            @RequestParam long customerId,
            @RequestParam long conversationId,
            @RequestParam(required = false) Long messageId) {
        return Result.success(
                chats.pickupEvidence(
                        actorId,
                        actorType,
                        orderId,
                        merchantId,
                        customerId,
                        conversationId,
                        messageId));
    }
}
