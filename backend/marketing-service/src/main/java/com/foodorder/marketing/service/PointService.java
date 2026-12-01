package com.foodorder.marketing.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.marketing.dto.PointExchangeItemQueryDTO;
import com.foodorder.marketing.dto.PointExchangeItemSaveDTO;
import com.foodorder.marketing.dto.PointExchangeRequestDTO;
import com.foodorder.marketing.dto.PointRecordQueryDTO;
import com.foodorder.marketing.entity.PointRecord;
import com.foodorder.marketing.vo.PointAccountVO;
import com.foodorder.marketing.vo.PointExchangeItemVO;
import com.foodorder.marketing.vo.PointExchangeOrderVO;
import com.foodorder.marketing.vo.PointSignInVO;

import java.math.BigDecimal;

public interface PointService {
    PointAccountVO getAccount(Long userId);

    Page<PointRecord> pageRecords(Long userId, PointRecordQueryDTO dto);

    PointSignInVO signIn(Long userId);

    PointSignInVO getTodaySignInStatus(Long userId);

    Page<PointExchangeItemVO> pageAvailableExchangeItems(PointExchangeItemQueryDTO dto);

    Page<PointExchangeItemVO> pageAdminExchangeItems(PointExchangeItemQueryDTO dto);

    void createExchangeItem(PointExchangeItemSaveDTO dto);

    void updateExchangeItem(Long id, PointExchangeItemSaveDTO dto);

    void updateExchangeItemStatus(Long id, String status);

    void deleteExchangeItem(Long id);

    PointExchangeOrderVO exchange(Long userId, Long itemId, PointExchangeRequestDTO dto);

    Page<PointExchangeOrderVO> pageMyExchangeOrders(Long userId, PointRecordQueryDTO dto);

    void grantOrderReward(Long userId, Long orderId, BigDecimal paidAmount);

    void deductRefundedOrderPoints(Long userId, Long orderId);
}
