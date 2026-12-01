package com.foodorder.order.controller;

import com.foodorder.common.constant.SecurityConstants;
import com.foodorder.common.result.Result;
import com.foodorder.order.dto.OrderQuoteDTO;
import com.foodorder.order.service.OrderQuoteService;
import com.foodorder.order.vo.OrderQuoteVO;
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
@RequestMapping("/api/order/quote")
public class OrderQuoteController {
    private final OrderQuoteService quoteService;
    public OrderQuoteController(OrderQuoteService quoteService) { this.quoteService = quoteService; }

    @PostMapping
    public Result<OrderQuoteVO> create(@RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
                                       @Valid @RequestBody OrderQuoteDTO dto) {
        return Result.success(quoteService.createQuote(requireUserId(userId), dto));
    }

    @GetMapping("/{quoteNo}")
    public Result<OrderQuoteVO> get(@RequestHeader(value = SecurityConstants.USER_ID_HEADER, required = false) Long userId,
                                    @PathVariable String quoteNo) {
        return Result.success(quoteService.getQuote(requireUserId(userId), quoteNo));
    }
}
