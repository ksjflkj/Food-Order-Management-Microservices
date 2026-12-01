package com.foodorder.aichat.client;

import com.foodorder.aichat.client.dto.AdminOrderDTO;
import com.foodorder.aichat.client.dto.AdminAssistantRefundQueueDTO;
import com.foodorder.aichat.client.dto.AdminOrderDetailDTO;
import com.foodorder.aichat.client.dto.MerchantAssistantOrderDetailDTO;
import com.foodorder.aichat.client.dto.MerchantAssistantOrderSearchDTO;
import com.foodorder.aichat.client.dto.MerchantOrderWorkloadDTO;
import com.foodorder.aichat.client.dto.MerchantOrderWorkbenchDTO;
import com.foodorder.aichat.client.dto.MerchantSalesTrendDTO;
import com.foodorder.aichat.client.dto.OrderDetailDTO;
import com.foodorder.aichat.client.dto.OrderListDTO;
import com.foodorder.aichat.client.dto.PageResponseDTO;
import com.foodorder.common.result.Result;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@FeignClient(name = "order-service", contextId = "chatOrderContextClient")
public interface OrderContextClient {
    @GetMapping("/internal/order/assistant/admin/refund-queue")
    Result<AdminAssistantRefundQueueDTO> adminRefundQueue(
            @RequestParam("actorId") Long actorId,
            @RequestParam("actorRole") String role,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "merchantId", required = false) Long merchantId,
            @RequestParam(value = "from", required = false) String from,
            @RequestParam(value = "to", required = false) String to,
            @RequestParam(value = "minAmount", required = false) java.math.BigDecimal minAmount,
            @RequestParam(value = "maxAmount", required = false) java.math.BigDecimal maxAmount,
            @RequestParam("limit") Integer limit
    );
    @GetMapping("/internal/order/context/user-orders")
    Result<List<OrderListDTO>> myOrders(@RequestParam("actorId") Long userId);

    @GetMapping("/internal/order/context/user-orders/{id}")
    Result<OrderDetailDTO> orderDetail(
            @RequestParam("actorId") Long userId,
            @PathVariable("id") Long id
    );

    @GetMapping("/internal/order/merchant-workload")
    Result<MerchantOrderWorkloadDTO> merchantOrderWorkload(
            @RequestParam("merchantIds") List<Long> merchantIds,
            @RequestParam("limit") Integer limit
    );

    @GetMapping("/internal/order/assistant/merchants/workbench")
    Result<MerchantOrderWorkbenchDTO> assistantMerchantOrderWorkbench(
            @RequestParam("actorId") Long actorId,
            @RequestParam(value = "merchantId", required = false) Long merchantId,
            @RequestParam("focus") String focus,
            @RequestParam("limit") Integer limit
    );

    @GetMapping("/internal/order/assistant/merchants/sales-trends")
    Result<MerchantSalesTrendDTO> assistantMerchantSalesTrends(
            @RequestParam("actorId") Long actorId,
            @RequestParam(value = "merchantId", required = false) Long merchantId,
            @RequestParam("days") Integer days,
            @RequestParam("comparePrevious") Boolean comparePrevious,
            @RequestParam("topLimit") Integer topLimit
    );

    @GetMapping("/internal/order/assistant/merchants/orders")
    Result<MerchantAssistantOrderSearchDTO> assistantMerchantOrders(
            @RequestParam("actorId") Long actorId,
            @RequestParam(value = "merchantId", required = false) Long merchantId,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "refundStatus", required = false) String refundStatus,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "createdFrom", required = false) String createdFrom,
            @RequestParam(value = "createdTo", required = false) String createdTo,
            @RequestParam("limit") Integer limit
    );

    @GetMapping("/internal/order/assistant/merchants/orders/{orderId}")
    Result<MerchantAssistantOrderDetailDTO> assistantMerchantOrderDetail(
            @RequestParam("actorId") Long actorId,
            @PathVariable("orderId") Long orderId
    );

    @GetMapping("/internal/order/context/admin-orders")
    Result<PageResponseDTO<AdminOrderDTO>> adminOrders(
            @RequestParam("actorId") Long userId,
            @RequestParam("actorRole") String role,
            @RequestParam("current") Long current,
            @RequestParam("size") Long size
    );

    @GetMapping("/internal/order/context/admin-orders")
    Result<PageResponseDTO<AdminOrderDTO>> adminOrdersByFilter(
            @RequestParam("actorId") Long userId,
            @RequestParam("actorRole") String role,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "refundStatus", required = false) String refundStatus,
            @RequestParam("current") Long current,
            @RequestParam("size") Long size
    );

    @GetMapping("/internal/order/context/admin-orders/{id}")
    Result<AdminOrderDetailDTO> adminOrderDetail(
            @RequestParam("actorId") Long userId,
            @RequestParam("actorRole") String role,
            @PathVariable("id") Long id
    );
}
