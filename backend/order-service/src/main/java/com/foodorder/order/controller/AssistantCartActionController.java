package com.foodorder.order.controller;

import com.foodorder.common.result.Result;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.order.dto.AssistantCartMutationRequest;
import com.foodorder.order.dto.AssistantCartPreviewRequest;
import com.foodorder.order.service.CartService;
import com.foodorder.order.vo.AssistantCartMutationVO;
import com.foodorder.order.vo.AssistantCartPreviewVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.function.Supplier;

@RestController
@RequestMapping("/internal/order/assistant/actions/users/{userId}")
public class AssistantCartActionController {
    private final CartService cartService;

    public AssistantCartActionController(CartService cartService) {
        this.cartService = cartService;
    }

    @PostMapping("/cart-preview")
    public Result<AssistantCartPreviewVO> preview(
            @PathVariable Long userId,
            @Valid @RequestBody AssistantCartPreviewRequest request
    ) {
        return invoke(() -> cartService.previewAssistantMutation(userId, request));
    }

    @PostMapping("/cart")
    public Result<AssistantCartMutationVO> mutate(
            @PathVariable Long userId,
            @Valid @RequestBody AssistantCartMutationRequest request
    ) {
        return invoke(() -> cartService.applyAssistantMutation(userId, request));
    }

    private <T> Result<T> invoke(Supplier<T> action) {
        try {
            return Result.success(action.get());
        } catch (BusinessException ex) {
            return Result.fail(ex.getCode(), ex.getMessage());
        }
    }
}
