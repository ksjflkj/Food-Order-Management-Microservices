package com.foodorder.order.controller;

import com.foodorder.common.result.Result;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.order.dto.AssistantOrderCreateRequest;
import com.foodorder.order.dto.AssistantOrderPreviewRequest;
import com.foodorder.order.service.AssistantOrderApplicationService;
import com.foodorder.order.vo.AssistantOrderCreatedVO;
import com.foodorder.order.vo.AssistantOrderPreviewVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.function.Supplier;

@RestController
@RequestMapping("/internal/order/assistant/actions/users/{userId}")
public class AssistantOrderActionController {
    private final AssistantOrderApplicationService service;

    public AssistantOrderActionController(AssistantOrderApplicationService service) {
        this.service = service;
    }

    @PostMapping("/order-preview")
    public Result<AssistantOrderPreviewVO> preview(
            @PathVariable Long userId,
            @Valid @RequestBody AssistantOrderPreviewRequest request
    ) {
        return invoke(() -> service.preview(userId, request));
    }

    @PostMapping("/orders")
    public Result<AssistantOrderCreatedVO> create(
            @PathVariable Long userId,
            @Valid @RequestBody AssistantOrderCreateRequest request
    ) {
        return invoke(() -> service.create(userId, request));
    }

    private <T> Result<T> invoke(Supplier<T> action) {
        try {
            return Result.success(action.get());
        } catch (BusinessException ex) {
            return Result.fail(ex.getCode(), ex.getMessage(), ex.getOutcome());
        }
    }
}
