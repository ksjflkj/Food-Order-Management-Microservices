package com.foodorder.order.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.order.dto.FulfillmentCommand;
import com.foodorder.order.service.impl.OrderFulfillmentCoordinator;
import com.foodorder.order.vo.FulfillmentActionVO;
import com.foodorder.order.vo.FulfillmentHistoryVO;
import com.foodorder.order.vo.FulfillmentRemainingRefundPreviewVO;
import com.foodorder.order.vo.PickupCodeVO;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.ROLE_MERCHANT;
import static com.foodorder.common.security.RequestIdentity.requireAdmin;
import static com.foodorder.common.security.RequestIdentity.requireUserId;

@RestController
public class OrderFulfillmentController {
    private final OrderFulfillmentCoordinator fulfillment;

    public OrderFulfillmentController(OrderFulfillmentCoordinator fulfillment) {
        this.fulfillment = fulfillment;
    }

    @PostMapping("/api/admin/order/{id}/fulfillment-refund-preview")
    public Result<FulfillmentRemainingRefundPreviewVO> previewRemainingRefund(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actorId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id,
            @Valid @RequestBody com.foodorder.order.dto.FulfillmentResolutionInput input) {
        requireAdmin(actorId, role);
        return Result.success(fulfillment.previewRemainingRefund(actorId, id, input));
    }

    @PostMapping("/api/order/{id}/fulfillment/{action}")
    public Result<FulfillmentActionVO> user(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id,
            @PathVariable String action,
            @Valid @RequestBody FulfillmentCommand command) {
        return result(fulfillment.execute("USER", requireUserId(userId), id, action, command));
    }

    @PostMapping("/api/merchant/order/{id}/fulfillment/{action}")
    public Result<FulfillmentActionVO> merchant(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id,
            @PathVariable String action,
            @Valid @RequestBody FulfillmentCommand command) {
        requireUserId(userId);
        if (!ROLE_MERCHANT.equals(role)) {
            throw new BusinessException(403, "无权操作");
        }
        return result(fulfillment.execute("MERCHANT", userId, id, action, command));
    }

    @PostMapping("/api/admin/order/{id}/fulfillment/{action}")
    public Result<FulfillmentActionVO> admin(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id,
            @PathVariable String action,
            @Valid @RequestBody FulfillmentCommand command) {
        requireAdmin(userId, role);
        return result(fulfillment.execute("ADMIN", userId, id, action, command));
    }

    @GetMapping("/api/order/{id}/pickup-code")
    public Result<PickupCodeVO> code(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id,
            HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Pragma", "no-cache");
        return Result.success(fulfillment.pickupCode(requireUserId(userId), id));
    }

    @GetMapping("/api/order/{id}/fulfillment-history")
    public Result<FulfillmentHistoryVO> userHistory(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id) {
        return Result.success(fulfillment.history("USER", requireUserId(userId), id));
    }

    @GetMapping("/api/merchant/order/{id}/fulfillment-history")
    public Result<FulfillmentHistoryVO> merchantHistory(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id) {
        requireUserId(userId);
        if (!ROLE_MERCHANT.equals(role)) {
            throw new BusinessException(403, "无权操作");
        }
        return Result.success(fulfillment.history("MERCHANT", userId, id));
    }

    @GetMapping("/api/admin/order/{id}/fulfillment-history")
    public Result<FulfillmentHistoryVO> adminHistory(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id) {
        requireAdmin(userId, role);
        return Result.success(fulfillment.history("ADMIN", userId, id));
    }

    private Result<FulfillmentActionVO> result(FulfillmentActionVO action) {
        return "DENIED".equals(action.getResultStatus())
                ? Result.fail(409, action.getResultMessage())
                : Result.success(action);
    }

    @GetMapping("/api/order/{id}/fulfillment-request/{requestNo}")
    public Result<FulfillmentActionVO> userResult(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id,
            @PathVariable String requestNo) {
        return Result.success(
                fulfillment.requestResult("USER", requireUserId(userId), id, requestNo));
    }

    @GetMapping("/api/merchant/order/{id}/fulfillment-request/{requestNo}")
    public Result<FulfillmentActionVO> merchantResult(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id,
            @PathVariable String requestNo) {
        requireUserId(userId);
        if (!ROLE_MERCHANT.equals(role)) {
            throw new BusinessException(403, "无权操作");
        }
        return Result.success(fulfillment.requestResult("MERCHANT", userId, id, requestNo));
    }

    @GetMapping("/api/admin/order/{id}/fulfillment-request/{requestNo}")
    public Result<FulfillmentActionVO> adminResult(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id,
            @PathVariable String requestNo) {
        requireAdmin(userId, role);
        return Result.success(fulfillment.requestResult("ADMIN", userId, id, requestNo));
    }
}
