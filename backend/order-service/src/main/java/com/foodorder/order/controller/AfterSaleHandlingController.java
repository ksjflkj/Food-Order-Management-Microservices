package com.foodorder.order.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.order.dto.AfterSaleHandlingCommand;
import com.foodorder.order.dto.AfterSaleWorkbenchQuery;
import com.foodorder.order.service.impl.AfterSaleService;
import com.foodorder.order.service.impl.AfterSaleWorkbenchQueryService;
import com.foodorder.order.vo.AfterSaleActionVO;
import com.foodorder.order.vo.AfterSaleWorkbenchVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.ROLE_MERCHANT;
import static com.foodorder.common.security.RequestIdentity.requireAdmin;
import static com.foodorder.common.security.RequestIdentity.requireUserId;

@RestController
public class AfterSaleHandlingController {
    private final AfterSaleService sales;
    private final AfterSaleWorkbenchQueryService workbench;

    public AfterSaleHandlingController(
            AfterSaleService sales, AfterSaleWorkbenchQueryService workbench) {
        this.sales = sales;
        this.workbench = workbench;
    }

    @GetMapping("/api/admin/order/after-sales/workbench")
    public Result<AfterSaleWorkbenchVO> adminWorkbench(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actorId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @ModelAttribute AfterSaleWorkbenchQuery query) {
        requireAdmin(actorId, role);
        return Result.success(workbench.query("ADMIN", actorId, query));
    }

    @GetMapping("/api/merchant/order/after-sales/workbench")
    public Result<AfterSaleWorkbenchVO> merchantWorkbench(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actorId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @ModelAttribute AfterSaleWorkbenchQuery query) {
        requireUserId(actorId);
        if (!ROLE_MERCHANT.equals(role)) throw new BusinessException(403, "无权查询商家售后");
        return Result.success(workbench.query("MERCHANT", actorId, query));
    }

    @PostMapping("/api/admin/order/{id}/after-sales/{saleId}/handling/{action}")
    public Result<AfterSaleActionVO> action(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actorId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id,
            @PathVariable Long saleId,
            @PathVariable String action,
            @Valid @RequestBody AfterSaleHandlingCommand command) {
        requireAdmin(actorId, role);
        return Result.success(
                sales.handlingAction(
                        actorId, id, saleId, action.toUpperCase(java.util.Locale.ROOT), command));
    }

    @GetMapping("/api/admin/order/{id}/after-sales/handling/requests/{requestNo}")
    public Result<AfterSaleActionVO> request(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actorId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id,
            @PathVariable String requestNo) {
        requireAdmin(actorId, role);
        return Result.success(sales.requestResult("ADMIN", actorId, id, requestNo));
    }

    @GetMapping("/internal/order/assistant/admin/after-sale-queue")
    public Result<AfterSaleWorkbenchVO> assistantAdmin(
            @RequestHeader(SecurityConstants.INTERNAL_CALLER_HEADER) String caller,
            @RequestParam Long actorId,
            @RequestParam String actorRole,
            @ModelAttribute AfterSaleWorkbenchQuery query) {
        requireAssistant(caller);
        requireAdmin(actorId, actorRole);
        return Result.success(workbench.query("ADMIN", actorId, query));
    }

    @GetMapping("/internal/order/assistant/merchant/after-sale-queue")
    public Result<AfterSaleWorkbenchVO> assistantMerchant(
            @RequestHeader(SecurityConstants.INTERNAL_CALLER_HEADER) String caller,
            @RequestParam Long actorId,
            @RequestParam String actorRole,
            @ModelAttribute AfterSaleWorkbenchQuery query) {
        requireAssistant(caller);
        requireUserId(actorId);
        if (!ROLE_MERCHANT.equals(actorRole)) throw new BusinessException(403, "无权查询商家售后");
        return Result.success(workbench.query("MERCHANT", actorId, query));
    }

    private static void requireAssistant(String caller) {
        if (!"ai-chat-service".equals(caller)) throw new BusinessException(403, "仅助手服务可查询");
    }
}
