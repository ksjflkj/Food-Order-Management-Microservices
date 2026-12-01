package com.foodorder.order.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.order.dto.AfterSaleActionCommand;
import com.foodorder.order.dto.AfterSaleApplyCommand;
import com.foodorder.order.service.impl.AfterSaleService;
import com.foodorder.order.vo.AfterSaleActionVO;
import com.foodorder.order.vo.AfterSaleOverviewVO;
import com.foodorder.order.vo.AfterSalePreviewVO;
import com.foodorder.order.vo.AfterSaleVO;
import com.foodorder.order.vo.EvidenceDraftVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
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
public class AfterSaleController {
    private final AfterSaleService service;
    private final com.foodorder.order.service.impl.OrderEvidenceService evidence;

    public AfterSaleController(AfterSaleService service) {
        this.service = service;
        this.evidence = null;
    }

    @org.springframework.beans.factory.annotation.Autowired
    public AfterSaleController(
            AfterSaleService service,
            com.foodorder.order.service.impl.OrderEvidenceService evidence) {
        this.service = service;
        this.evidence = evidence;
    }

    @GetMapping("/api/order/{id}/after-sales/evidence")
    public Result<java.util.List<EvidenceDraftVO>> drafts(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id) {
        return Result.success(evidence.drafts(requireUserId(userId), id));
    }

    @GetMapping("/api/order/{id}/after-sales/overview")
    public Result<AfterSaleOverviewVO> overview(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id) {
        return Result.success(service.overview("USER", requireUserId(userId), id));
    }

    @GetMapping("/api/order/{id}/after-sales")
    public Result<Page<AfterSaleVO>> history(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id,
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "10") Long size,
            @RequestParam(required = false) Long focusAfterSaleId) {
        return Result.success(
                service.history(
                        "USER", requireUserId(userId), id, current, size, focusAfterSaleId));
    }

    @PostMapping("/api/order/{id}/after-sales/preview")
    public Result<AfterSalePreviewVO> preview(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id,
            @Valid @RequestBody AfterSaleApplyCommand command) {
        return Result.success(service.preview(requireUserId(userId), id, command));
    }

    @PostMapping("/api/order/{id}/after-sales")
    public Result<AfterSaleActionVO> apply(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id,
            @Valid @RequestBody AfterSaleApplyCommand command) {
        return Result.success(service.apply(requireUserId(userId), id, command));
    }

    @PostMapping("/api/order/{id}/after-sales/{saleId}/{action}")
    public Result<AfterSaleActionVO> action(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id,
            @PathVariable Long saleId,
            @PathVariable String action,
            @Valid @RequestBody AfterSaleActionCommand command) {
        return Result.success(
                service.execute(
                        "USER",
                        requireUserId(userId),
                        id,
                        saleId,
                        action.toUpperCase(java.util.Locale.ROOT),
                        command));
    }

    @GetMapping("/api/order/{id}/after-sales/requests/{requestNo}")
    public Result<AfterSaleActionVO> request(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @PathVariable Long id,
            @PathVariable String requestNo) {
        return Result.success(service.requestResult("USER", requireUserId(userId), id, requestNo));
    }

    @GetMapping("/api/merchant/order/{id}/after-sales/overview")
    public Result<AfterSaleOverviewVO> merchantOverview(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id) {
        return Result.success(service.overview("MERCHANT", merchant(userId, role), id));
    }

    @GetMapping("/api/merchant/order/{id}/after-sales")
    public Result<Page<AfterSaleVO>> merchantHistory(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id,
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "10") Long size,
            @RequestParam(required = false) Long focusAfterSaleId) {
        return Result.success(
                service.history(
                        "MERCHANT", merchant(userId, role), id, current, size, focusAfterSaleId));
    }

    @PostMapping("/api/merchant/order/{id}/after-sales/{saleId}/{action}")
    public Result<AfterSaleActionVO> merchantAction(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id,
            @PathVariable Long saleId,
            @PathVariable String action,
            @Valid @RequestBody AfterSaleActionCommand command) {
        return Result.success(
                service.execute(
                        "MERCHANT",
                        merchant(userId, role),
                        id,
                        saleId,
                        action.toUpperCase(java.util.Locale.ROOT),
                        command));
    }

    @GetMapping("/api/merchant/order/{id}/after-sales/requests/{requestNo}")
    public Result<AfterSaleActionVO> merchantRequest(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id,
            @PathVariable String requestNo) {
        return Result.success(
                service.requestResult("MERCHANT", merchant(userId, role), id, requestNo));
    }

    @GetMapping("/api/admin/order/{id}/after-sales/overview")
    public Result<AfterSaleOverviewVO> adminOverview(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id) {
        requireAdmin(userId, role);
        return Result.success(service.overview("ADMIN", userId, id));
    }

    @GetMapping("/api/admin/order/{id}/after-sales")
    public Result<Page<AfterSaleVO>> adminHistory(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id,
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "10") Long size,
            @RequestParam(required = false) Long focusAfterSaleId) {
        requireAdmin(userId, role);
        return Result.success(
                service.history("ADMIN", userId, id, current, size, focusAfterSaleId));
    }

    @PostMapping("/api/admin/order/{id}/after-sales/{saleId}/{action}")
    public Result<AfterSaleActionVO> adminAction(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id,
            @PathVariable Long saleId,
            @PathVariable String action,
            @Valid @RequestBody AfterSaleActionCommand command) {
        requireAdmin(userId, role);
        return Result.success(
                service.execute(
                        "ADMIN",
                        userId,
                        id,
                        saleId,
                        action.toUpperCase(java.util.Locale.ROOT),
                        command));
    }

    @GetMapping("/api/admin/order/{id}/after-sales/requests/{requestNo}")
    public Result<AfterSaleActionVO> adminRequest(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @PathVariable Long id,
            @PathVariable String requestNo) {
        requireAdmin(userId, role);
        return Result.success(service.requestResult("ADMIN", userId, id, requestNo));
    }

    private Long merchant(Long userId, String role) {
        requireUserId(userId);
        if (!ROLE_MERCHANT.equals(role)) throw new BusinessException(403, "无权操作商家售后");
        return userId;
    }
}
