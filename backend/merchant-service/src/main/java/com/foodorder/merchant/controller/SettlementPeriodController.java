package com.foodorder.merchant.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.merchant.service.impl.MerchantSettlementReadService;
import com.foodorder.merchant.service.impl.MerchantStatementService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

import static com.foodorder.common.security.RequestIdentity.requireAdmin;

@RestController
public class SettlementPeriodController {
    public record Generate(@NotNull @Positive Long merchantId, @NotNull LocalDate periodDate) {}

    private final MerchantSettlementReadService queries;
    private final MerchantStatementService statements;
    private final com.foodorder.merchant.config.MerchantSettlementProperties properties;

    public SettlementPeriodController(
            MerchantSettlementReadService queries,
            MerchantStatementService statements,
            com.foodorder.merchant.config.MerchantSettlementProperties properties) {
        this.queries = queries;
        this.statements = statements;
        this.properties = properties;
    }

    @ModelAttribute
    public void checkAdminPath(
            jakarta.servlet.http.HttpServletRequest request,
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actor,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role) {
        if (request.getRequestURI().startsWith("/api/admin/")) requireAdmin(actor, role);
    }

    @GetMapping({"/api/merchant/settlement/items", "/api/admin/merchant/settlement/items"})
    public Result<MerchantSettlementReadService.Items> items(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actor,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @RequestParam Long merchantId,
            @RequestParam(defaultValue = "ALL") String state,
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "10") Long size) {
        return Result.success(queries.items(role, actor, merchantId, state, current, size));
    }

    @GetMapping({
        "/api/merchant/settlement/statements",
        "/api/admin/merchant/settlement/statements"
    })
    public Result<
                    com.baomidou.mybatisplus.extension.plugins.pagination.Page<
                            com.foodorder.merchant.vo.SettlementStatementVO>>
            statements(
                    @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false)
                            Long actor,
                    @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                            String role,
                    @RequestParam Long merchantId,
                    @RequestParam(required = false) LocalDate from,
                    @RequestParam(required = false) LocalDate to,
                    @RequestParam(defaultValue = "1") Long current,
                    @RequestParam(defaultValue = "10") Long size) {
        return Result.success(queries.statements(role, actor, merchantId, from, to, current, size));
    }

    @GetMapping({
        "/api/merchant/settlement/statements/{id}",
        "/api/admin/merchant/settlement/statements/{id}"
    })
    public Result<MerchantSettlementReadService.StatementDetail> detail(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actor,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @RequestParam Long merchantId,
            @PathVariable Long id,
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "10") Long size) {
        return Result.success(queries.detail(role, actor, merchantId, id, current, size));
    }

    @PostMapping("/api/admin/merchant/settlement/statements")
    public Result<Long> generate(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actor,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @Valid @RequestBody Generate command) {
        requireAdmin(actor, role);
        if (!properties.statementsEnabled())
            throw new com.foodorder.common.exception.BusinessException(409, "账期生成尚未开放");
        queries.authorize(role, actor, command.merchantId());
        Long id = statements.start(command.merchantId(), command.periodDate());
        statements.buildPage(id, 100);
        return Result.success(id);
    }
}
