package com.foodorder.aichat.client;

import com.foodorder.aichat.client.dto.AssistantOrderCreateCommand;
import com.foodorder.aichat.client.dto.AssistantOrderCreatedDTO;
import com.foodorder.aichat.client.dto.AssistantOrderPreviewCommand;
import com.foodorder.aichat.client.dto.AssistantOrderPreviewDTO;
import com.foodorder.aichat.client.dto.AssistantRefundEligibilityDTO;
import com.foodorder.aichat.client.dto.AssistantRefundPreviewCommand;
import com.foodorder.aichat.client.dto.AssistantRefundPreviewDTO;
import com.foodorder.aichat.client.dto.AssistantRefundSubmitCommand;
import com.foodorder.aichat.client.dto.AssistantRefundSubmittedDTO;
import com.foodorder.aichat.client.dto.AssistantCartMutationCommand;
import com.foodorder.aichat.client.dto.AssistantCartMutationDTO;
import com.foodorder.aichat.client.dto.AssistantCartPreviewCommand;
import com.foodorder.aichat.client.dto.AssistantCartPreviewDTO;
import com.foodorder.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(name = "order-service", contextId = "assistantOrderActionClient")
public interface OrderActionClient {
    @GetMapping("/internal/order/assistant/actions/users/{userId}/orders/{orderId}/after-sales/options")
    Result<com.foodorder.aichat.client.dto.AfterSaleOptionsDTO> afterSaleOptions(@PathVariable("userId") Long userId,@PathVariable("orderId") Long orderId);
    @PostMapping("/internal/order/assistant/actions/users/{userId}/orders/{orderId}/after-sales/preview")
    Result<com.foodorder.aichat.client.dto.AfterSalePreviewDTO> previewAfterSale(@PathVariable("userId") Long userId,@PathVariable("orderId") Long orderId,
            @RequestBody com.foodorder.aichat.client.dto.AfterSaleApplyCommand command);
    @PostMapping("/internal/order/assistant/actions/users/{userId}/orders/{orderId}/after-sales")
    Result<com.foodorder.aichat.client.dto.AfterSaleActionDTO> applyAfterSale(@PathVariable("userId") Long userId,@PathVariable("orderId") Long orderId,
            @RequestBody com.foodorder.aichat.client.dto.AfterSaleApplyCommand command);
    @PostMapping("/internal/order/assistant/actions/users/{userId}/order-preview")
    Result<AssistantOrderPreviewDTO> previewOrder(
            @PathVariable("userId") Long userId,
            @RequestBody AssistantOrderPreviewCommand request
    );

    @PostMapping("/internal/order/assistant/actions/users/{userId}/orders")
    Result<AssistantOrderCreatedDTO> createOrder(
            @PathVariable("userId") Long userId,
            @RequestBody AssistantOrderCreateCommand request
    );

    @PostMapping("/internal/order/assistant/actions/users/{userId}/cart-preview")
    Result<AssistantCartPreviewDTO> previewCart(
            @PathVariable("userId") Long userId,
            @RequestBody AssistantCartPreviewCommand request
    );

    @PostMapping("/internal/order/assistant/actions/users/{userId}/cart")
    Result<AssistantCartMutationDTO> mutateCart(
            @PathVariable("userId") Long userId,
            @RequestBody AssistantCartMutationCommand request
    );

    @GetMapping("/internal/order/assistant/actions/users/{userId}/orders/{orderId}/refund-eligibility")
    Result<AssistantRefundEligibilityDTO> refundEligibility(
            @PathVariable("userId") Long userId,
            @PathVariable("orderId") Long orderId
    );

    @PostMapping("/internal/order/assistant/actions/users/{userId}/orders/{orderId}/refund-preview")
    Result<AssistantRefundPreviewDTO> previewRefund(
            @PathVariable("userId") Long userId,
            @PathVariable("orderId") Long orderId,
            @RequestBody AssistantRefundPreviewCommand request
    );

    @PostMapping("/internal/order/assistant/actions/users/{userId}/orders/{orderId}/refund-requests")
    Result<AssistantRefundSubmittedDTO> submitRefund(
            @PathVariable("userId") Long userId,
            @PathVariable("orderId") Long orderId,
            @RequestBody AssistantRefundSubmitCommand request
    );
}
