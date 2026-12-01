package com.foodorder.order.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.order.dto.FulfillmentExceptionQuery;
import com.foodorder.order.service.impl.FulfillmentExceptionQueryService;
import com.foodorder.order.vo.FulfillmentExceptionQueueVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import static com.foodorder.common.security.RequestIdentity.ROLE_MERCHANT;
import static com.foodorder.common.security.RequestIdentity.requireAdmin;
import static com.foodorder.common.security.RequestIdentity.requireUserId;

@RestController
public class FulfillmentExceptionController {
    private final FulfillmentExceptionQueryService queries;

    public FulfillmentExceptionController(FulfillmentExceptionQueryService queries) {
        this.queries = queries;
    }

    @GetMapping("/api/merchant/order/fulfillment-exceptions")
    public Result<FulfillmentExceptionQueueVO> merchant(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actorId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @ModelAttribute FulfillmentExceptionQuery query) {
        requireUserId(actorId);
        if (!ROLE_MERCHANT.equals(role)) throw new BusinessException(403, "无权查询履约异常");
        return Result.success(queries.query("MERCHANT", actorId, query));
    }

    @GetMapping("/api/admin/order/fulfillment-exceptions")
    public Result<FulfillmentExceptionQueueVO> admin(
            @RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long actorId,
            @RequestHeader(value = SecurityConstants.USER_ROLE_HEADER, required = false)
                    String role,
            @ModelAttribute FulfillmentExceptionQuery query) {
        requireAdmin(actorId, role);
        return Result.success(queries.query("ADMIN", actorId, query));
    }
}
