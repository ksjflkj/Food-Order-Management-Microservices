package com.foodorder.order.controller;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.order.dto.AssistantRefundPreviewRequest;
import com.foodorder.order.dto.AssistantRefundSubmitRequest;
import com.foodorder.order.service.impl.AssistantRefundApplicationService;
import com.foodorder.order.vo.AssistantRefundEligibilityVO;
import com.foodorder.order.vo.AssistantRefundPreviewVO;
import com.foodorder.order.vo.AssistantRefundSubmittedVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.function.Supplier;

@RestController
@RequestMapping("/internal/order/assistant/actions/users/{userId}/orders/{orderId}")
public class AssistantRefundActionController {
    private final AssistantRefundApplicationService service;

    public AssistantRefundActionController(AssistantRefundApplicationService service) {
        this.service = service;
    }

    @GetMapping("/refund-eligibility")
    public Result<AssistantRefundEligibilityVO> eligibility(
            @PathVariable Long userId,
            @PathVariable Long orderId
    ) {
        return invoke(() -> service.eligibility(userId, orderId));
    }

    @PostMapping("/refund-preview")
    public Result<AssistantRefundPreviewVO> preview(
            @PathVariable Long userId,
            @PathVariable Long orderId,
            @Valid @RequestBody AssistantRefundPreviewRequest request
    ) {
        return invoke(() -> service.preview(userId, orderId, request));
    }

    @PostMapping("/refund-requests")
    public Result<AssistantRefundSubmittedVO> submit(
            @PathVariable Long userId,
            @PathVariable Long orderId,
            @Valid @RequestBody AssistantRefundSubmitRequest request
    ) {
        return invoke(() -> service.submit(userId, orderId, request));
    }

    private <T> Result<T> invoke(Supplier<T> action) {
        try {
            return Result.success(action.get());
        } catch (BusinessException ex) {
            return Result.fail(ex.getCode(), ex.getMessage());
        }
    }
}
