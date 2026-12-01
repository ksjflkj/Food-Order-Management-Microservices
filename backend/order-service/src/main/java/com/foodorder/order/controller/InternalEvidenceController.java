package com.foodorder.order.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.order.dto.EvidenceUploadCommand;
import com.foodorder.order.service.impl.OrderEvidenceService;
import com.foodorder.order.vo.EvidencePermitVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.requireUserId;

@RestController
@RequestMapping("/internal/order/evidence")
public class InternalEvidenceController {
    private final OrderEvidenceService evidence;

    public InternalEvidenceController(OrderEvidenceService evidence) {
        this.evidence = evidence;
    }

    @PostMapping("/reserve")
    public Result<EvidencePermitVO> reserve(
            @RequestHeader(SecurityConstants.INTERNAL_CALLER_HEADER) String caller,
            @RequestHeader(SecurityConstants.USER_ID_HEADER) Long userId,
            @Valid @RequestBody EvidenceUploadCommand command) {
        requireFile(caller);
        return Result.success(evidence.reserve(requireUserId(userId), command));
    }

    @PostMapping("/{id}/ready")
    public Result<EvidencePermitVO> ready(
            @RequestHeader(SecurityConstants.INTERNAL_CALLER_HEADER) String caller,
            @RequestHeader(SecurityConstants.USER_ID_HEADER) Long userId,
            @PathVariable Long id) {
        requireFile(caller);
        return Result.success(evidence.ready(requireUserId(userId), id));
    }

    @GetMapping("/{id}/permit")
    public Result<EvidencePermitVO> permit(
            @RequestHeader(SecurityConstants.INTERNAL_CALLER_HEADER) String caller,
            @RequestHeader(SecurityConstants.USER_ID_HEADER) Long userId,
            @RequestHeader(SecurityConstants.USER_ROLE_HEADER) String role,
            @PathVariable Long id) {
        requireFile(caller);
        return Result.success(evidence.permit(role, requireUserId(userId), id));
    }

    @PostMapping("/{id}/retire")
    public Result<EvidencePermitVO> retire(
            @RequestHeader(SecurityConstants.INTERNAL_CALLER_HEADER) String caller,
            @RequestHeader(SecurityConstants.USER_ID_HEADER) Long userId,
            @PathVariable Long id) {
        requireFile(caller);
        return Result.success(evidence.retire(requireUserId(userId), id));
    }

    private static void requireFile(String caller) {
        if (!"file-service".equals(caller)) throw new BusinessException(403, "仅文件服务可调用凭证权限协议");
    }
}
