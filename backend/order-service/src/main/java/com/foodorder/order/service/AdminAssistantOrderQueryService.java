package com.foodorder.order.service;

import com.foodorder.common.constant.OrderRefundStatus;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.order.dto.AdminAssistantRefundAggregateDTO;
import com.foodorder.order.dto.AdminAssistantRefundQueueQueryDTO;
import com.foodorder.order.entity.Order;
import com.foodorder.order.mapper.OrderMapper;
import com.foodorder.order.vo.AdminAssistantRefundQueueVO;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class AdminAssistantOrderQueryService {
    private static final int MAX_LIMIT = 10;
    private static final Set<String> ALLOWED_STATUSES = Set.of(
            OrderRefundStatus.PENDING,
            OrderRefundStatus.REJECTED,
            OrderRefundStatus.ARBITRATING,
            OrderRefundStatus.PROCESSING,
            OrderRefundStatus.REFUNDED
    );
    private static final List<String> ACTIVE_STATUSES = List.of(
            OrderRefundStatus.PENDING,
            OrderRefundStatus.ARBITRATING,
            OrderRefundStatus.PROCESSING
    );

    private final OrderMapper orderMapper;

    public AdminAssistantOrderQueryService(OrderMapper orderMapper) {
        this.orderMapper = orderMapper;
    }

    public AdminAssistantRefundQueueVO refundQueue(AdminAssistantRefundQueueQueryDTO query) {
        AdminAssistantRefundQueueQueryDTO safeQuery = query == null
                ? new AdminAssistantRefundQueueQueryDTO() : query;
        int limit = normalizeLimit(safeQuery.getLimit());
        List<String> statuses = normalizeStatuses(safeQuery.getStatus());
        validateRange(safeQuery);

        LocalDateTime queriedAt = LocalDateTime.now();
        AdminAssistantRefundAggregateDTO aggregate = orderMapper.aggregateAdminAssistantRefundQueue(
                statuses,
                safeQuery.getMerchantId(),
                safeQuery.getFrom(),
                safeQuery.getTo(),
                safeQuery.getMinAmount(),
                safeQuery.getMaxAmount(),
                ACTIVE_STATUSES
        );
        AdminAssistantRefundAggregateDTO safeAggregate = aggregate == null
                ? new AdminAssistantRefundAggregateDTO() : aggregate;
        List<Order> orders = orderMapper.selectAdminAssistantRefundQueue(
                statuses,
                safeQuery.getMerchantId(),
                safeQuery.getFrom(),
                safeQuery.getTo(),
                safeQuery.getMinAmount(),
                safeQuery.getMaxAmount(),
                limit,
                OrderRefundStatus.PENDING,
                OrderRefundStatus.ARBITRATING,
                OrderRefundStatus.PROCESSING,
                OrderRefundStatus.REJECTED,
                OrderRefundStatus.REFUNDED
        );
        List<AdminAssistantRefundQueueVO.Item> items = orders == null ? List.of() : orders.stream()
                .filter(order -> order != null && order.getId() != null)
                .limit(limit)
                .map(this::toItem)
                .toList();
        return new AdminAssistantRefundQueueVO(
                zero(safeAggregate.getTotal()),
                zero(safeAggregate.getPendingCount()),
                zero(safeAggregate.getRejectedCount()),
                zero(safeAggregate.getArbitratingCount()),
                zero(safeAggregate.getProcessingCount()),
                zero(safeAggregate.getRefundedCount()),
                zero(safeAggregate.getPendingAmount()),
                elapsedMinutes(safeAggregate.getOldestPendingTime(), queriedAt),
                queriedAt,
                items
        );
    }

    private List<String> normalizeStatuses(String status) {
        if (status == null || status.isBlank()) {
            return ACTIVE_STATUSES;
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_STATUSES.contains(normalized)) {
            throw new BusinessException(400, "退款状态参数非法");
        }
        return List.of(normalized);
    }

    private int normalizeLimit(Integer limit) {
        int normalized = limit == null ? MAX_LIMIT : limit;
        if (normalized < 1 || normalized > MAX_LIMIT) {
            throw new BusinessException(400, "查询数量必须在1到10之间");
        }
        return normalized;
    }

    private void validateRange(AdminAssistantRefundQueueQueryDTO query) {
        if ((query.getFrom() == null) != (query.getTo() == null)) {
            throw new BusinessException(400, "开始时间和结束时间必须同时提供");
        }
        if (query.getFrom() != null && query.getFrom().isAfter(query.getTo())) {
            throw new BusinessException(400, "开始时间不能晚于结束时间");
        }
        if (query.getFrom() != null
                && Duration.between(query.getFrom(), query.getTo()).compareTo(Duration.ofDays(31)) > 0) {
            throw new BusinessException(400, "查询时间跨度不能超过31天");
        }
        if (query.getMinAmount() != null && query.getMinAmount().signum() < 0
                || query.getMaxAmount() != null && query.getMaxAmount().signum() < 0) {
            throw new BusinessException(400, "金额不能小于0");
        }
        if (query.getMinAmount() != null && query.getMaxAmount() != null
                && query.getMinAmount().compareTo(query.getMaxAmount()) > 0) {
            throw new BusinessException(400, "最小金额不能大于最大金额");
        }
    }

    private AdminAssistantRefundQueueVO.Item toItem(Order order) {
        String status = OrderRefundStatus.normalize(order.getRefundStatus());
        return new AdminAssistantRefundQueueVO.Item(
                order.getId(),
                order.getOrderNo(),
                order.getMerchantId(),
                order.getMerchantName(),
                zero(order.getTotalAmount()),
                status,
                order.getCreateTime(),
                order.getUpdateTime(),
                attentionType(status)
        );
    }

    private String attentionType(String status) {
        return switch (status) {
            case OrderRefundStatus.PENDING -> "MERCHANT_REVIEW";
            case OrderRefundStatus.ARBITRATING -> "PLATFORM_ARBITRATION";
            case OrderRefundStatus.PROCESSING -> "REFUND_PROCESSING";
            case OrderRefundStatus.REJECTED -> "REFUND_REJECTED";
            case OrderRefundStatus.REFUNDED -> "REFUNDED";
            default -> "REFUND";
        };
    }

    private Long elapsedMinutes(LocalDateTime start, LocalDateTime end) {
        if (start == null || !start.isBefore(end)) {
            return null;
        }
        return Duration.between(start, end).toMinutes();
    }

    private long zero(Long value) {
        return value == null ? 0L : value;
    }

    private BigDecimal zero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
