package com.foodorder.order.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.foodorder.common.constant.RefundReasonCode;
import com.foodorder.order.dto.AdminOrderQueryDTO;
import com.foodorder.order.dto.AssistantMerchantOrderQueryDTO;
import com.foodorder.order.dto.AssistantMerchantOrderWorkbenchQueryDTO;
import com.foodorder.order.dto.AssistantMerchantSalesTrendQueryDTO;
import com.foodorder.order.dto.MerchantOrderQueryDTO;
import com.foodorder.order.dto.OrderCreateDTO;
import com.foodorder.order.vo.AdminOrderDetailVO;
import com.foodorder.order.vo.AdminOrderVO;
import com.foodorder.order.vo.AssistantMerchantOrderDetailVO;
import com.foodorder.order.vo.AssistantMerchantOrderSearchVO;
import com.foodorder.order.vo.AssistantMerchantOrderWorkbenchVO;
import com.foodorder.order.vo.AssistantMerchantSalesTrendVO;
import com.foodorder.order.vo.MerchantOrderDetailVO;
import com.foodorder.order.vo.MerchantOrderVO;
import com.foodorder.order.vo.OrderCreateVO;
import com.foodorder.order.vo.OrderDetailVO;
import com.foodorder.order.vo.OrderListVO;
import com.foodorder.order.vo.OrderPaymentSnapshotVO;
import com.foodorder.order.vo.OrderReviewableVO;

import java.time.LocalDateTime;
import java.util.List;

public interface OrderService {
    OrderCreateVO createOrder(Long userId, OrderCreateDTO dto, String requestNo);

    OrderCreateVO getOrderCreateResult(Long userId, String requestNo);

    OrderCreateVO createAssistantOrder(
            Long userId,
            OrderCreateDTO dto,
            String actionId,
            java.math.BigDecimal expectedPayableAmount
    );

    Page<OrderListVO> pageMyOrders(Long userId, Long current, Long size);

    Page<OrderListVO> pageMyOrders(Long userId, Long current, Long size, String status);

    OrderDetailVO getOrderDetail(Long userId, Long id);

    void cancelOrder(Long userId, Long id);

    OrderPaymentSnapshotVO getPaymentSnapshot(Long userId, Long id);

    void markPaidByPayment(Long userId, Long id, String payNo);

    void markRefundedByPayment(Long userId, Long id, String refundNo);

    void confirmReceived(Long userId, Long id);

    void applyRefund(Long userId, Long id, String reason);

    void applyRefund(Long userId, Long id, RefundReasonCode reasonCode, String details);

    void applyAssistantRefund(Long userId, Long id, RefundReasonCode reasonCode, String details, String actionId);

    Page<MerchantOrderVO> pageMerchantOrders(Long merchantUserId, Long current, Long size);

    Page<MerchantOrderVO> pageMerchantOrders(Long merchantUserId, MerchantOrderQueryDTO query);

    MerchantOrderDetailVO getMerchantOrderDetail(Long merchantUserId, Long id);

    AssistantMerchantOrderSearchVO searchAssistantMerchantOrders(
            Long merchantUserId,
            AssistantMerchantOrderQueryDTO query
    );

    AssistantMerchantOrderDetailVO getAssistantMerchantOrderDetail(Long merchantUserId, Long id);

    AssistantMerchantOrderWorkbenchVO getAssistantMerchantOrderWorkbench(
            Long merchantUserId,
            AssistantMerchantOrderWorkbenchQueryDTO query
    );

    AssistantMerchantSalesTrendVO getAssistantMerchantSalesTrend(
            Long merchantUserId,
            AssistantMerchantSalesTrendQueryDTO query
    );

    void acceptOrder(Long merchantUserId, Long id);

    void completeOrder(Long merchantUserId, Long id);

    void agreeRefund(Long merchantUserId, Long id);

    void rejectRefund(Long merchantUserId, Long id, String rejectReason);

    void escalateToArbitration(Long userId, Long id);

    Page<AdminOrderVO> pageAdminOrders(AdminOrderQueryDTO dto);

    AdminOrderDetailVO getAdminOrderDetail(Long id);

    void resolveArbitration(Long id, boolean approve, String note);

    OrderReviewableVO getReviewableOrder(Long userId, Long id);

    List<Long> listOrderIdsByOrderNo(String orderNo);

    int cancelTimeoutPendingOrders(LocalDateTime now);

    int autoCompleteReadyOrders(LocalDateTime now);
}
