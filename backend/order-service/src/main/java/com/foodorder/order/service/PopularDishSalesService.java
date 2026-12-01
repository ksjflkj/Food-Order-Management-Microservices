package com.foodorder.order.service;

import com.foodorder.order.vo.PopularDishSalesVO;

public interface PopularDishSalesService {
    PopularDishSalesVO getLastSevenDays();
}
