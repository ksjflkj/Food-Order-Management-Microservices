package com.foodorder.order.controller;

import com.foodorder.common.result.Result;
import com.foodorder.order.dto.AdminAssistantRefundQueueQueryDTO;
import com.foodorder.order.service.AdminAssistantOrderQueryService;
import com.foodorder.order.vo.AdminAssistantRefundQueueVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireAdmin;

@RestController
@RequestMapping("/internal/order/assistant/admin")
public class InternalAdminAssistantOrderController {
    private final AdminAssistantOrderQueryService queryService;

    public InternalAdminAssistantOrderController(AdminAssistantOrderQueryService queryService) {
        this.queryService = queryService;
    }

    @GetMapping("/refund-queue")
    public Result<AdminAssistantRefundQueueVO> refundQueue(
            @RequestParam Long actorId,
            @RequestParam String actorRole,
            @Valid @ModelAttribute AdminAssistantRefundQueueQueryDTO query
    ) {
        requireAdmin(actorId, actorRole);
        return Result.success(queryService.refundQueue(query));
    }
}
