package com.foodorder.order.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.order.dto.AfterSaleApplyCommand;
import com.foodorder.order.service.impl.AfterSaleService;
import com.foodorder.order.vo.AfterSaleActionVO;
import com.foodorder.order.vo.AfterSaleOverviewVO;
import com.foodorder.order.vo.AfterSalePreviewVO;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 助手复用正式售后业务；凭证隐私内容和文件标识不进入助手提案。 */
@RestController
@RequestMapping("/internal/order/assistant/actions/users/{userId}/orders/{orderId}/after-sales")
public class AssistantAfterSaleController {
    private final AfterSaleService sales;

    public AssistantAfterSaleController(AfterSaleService sales) {
        this.sales = sales;
    }

    @GetMapping("/options")
    public Result<AfterSaleOverviewVO> options(
            @RequestHeader(SecurityConstants.INTERNAL_CALLER_HEADER) String caller,
            @PathVariable Long userId,
            @PathVariable Long orderId) {
        requireAssistant(caller);
        return Result.success(sales.overview("USER", userId, orderId));
    }

    @PostMapping("/preview")
    public Result<AfterSalePreviewVO> preview(
            @RequestHeader(SecurityConstants.INTERNAL_CALLER_HEADER) String caller,
            @PathVariable Long userId,
            @PathVariable Long orderId,
            @Valid @RequestBody AfterSaleApplyCommand command) {
        requireAssistant(caller);
        noEvidence(command);
        return Result.success(sales.preview(userId, orderId, command));
    }

    @PostMapping
    public Result<AfterSaleActionVO> apply(
            @RequestHeader(SecurityConstants.INTERNAL_CALLER_HEADER) String caller,
            @PathVariable Long userId,
            @PathVariable Long orderId,
            @Valid @RequestBody AfterSaleApplyCommand command) {
        requireAssistant(caller);
        noEvidence(command);
        return Result.success(sales.apply(userId, orderId, command));
    }

    private static void noEvidence(AfterSaleApplyCommand command) {
        if (!command.evidenceFileIds().isEmpty()) throw new BusinessException(400, "凭证请通过订单售后页面提交");
    }

    private static void requireAssistant(String caller) {
        if (!"ai-chat-service".equals(caller)) throw new BusinessException(403, "仅助手服务可调用售后提案协议");
    }
}
