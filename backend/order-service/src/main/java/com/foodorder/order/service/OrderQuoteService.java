package com.foodorder.order.service;

import com.foodorder.order.dto.OrderQuoteDTO;
import com.foodorder.order.vo.OrderQuoteVO;

public interface OrderQuoteService {
    OrderQuoteVO createQuote(Long userId, OrderQuoteDTO dto);
    OrderQuoteVO getQuote(Long userId, String quoteNo);
}
