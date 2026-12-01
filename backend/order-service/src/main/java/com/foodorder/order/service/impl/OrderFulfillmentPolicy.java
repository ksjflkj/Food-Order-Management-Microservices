package com.foodorder.order.service.impl;

import com.foodorder.order.entity.Order;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** 查询页与写事务共用的动作资格；凭据、原因、预计时间及版本仍需写事务单独校验。 */
final class OrderFulfillmentPolicy {
    private OrderFulfillmentPolicy() {}

    static List<String> allowed(Order order, String role) {
        return allowed(order, role, false);
    }

    static List<String> allowed(Order order, String role, boolean promiseEnrolled) {
        if (!Integer.valueOf(1).equals(order.getFulfillmentVersion())) {
            return List.of();
        }
        boolean resolveExisting =
                "ADMIN".equals(role)
                        && order.getOpenIssueCount() != null
                        && order.getOpenIssueCount() > 0;
        // 退款或取消不等于原争议已解决；只保留收尾入口，具体认领和处理版本仍由写事务校验。
        if (Set.of(
                        OrderStatus.COMPLETED,
                        OrderStatus.RECEIVED,
                        OrderStatus.CANCELLED,
                        OrderStatus.REFUNDED)
                .contains(order.getStatus())) {
            return resolveExisting ? List.of("RESOLVE_ISSUE") : List.of();
        }
        List<String> result = new ArrayList<>();
        result.add("REPORT_ISSUE");
        if (resolveExisting) {
            result.add("RESOLVE_ISSUE");
        }
        if (RefundStatus.isBlocking(order.getRefundStatus())) {
            return List.copyOf(result);
        }
        if ("MERCHANT".equals(role)) {
            if (OrderStatus.PAID.equals(order.getStatus())
                    && RefundStatus.NONE.equals(RefundStatus.normalize(order.getRefundStatus()))) {
                result.add("ACCEPT");
                result.add("REJECT");
            }
            if (OrderStatus.ACCEPTED.equals(order.getStatus())) {
                if (promiseEnrolled) {
                    result.add("UPDATE_ESTIMATE");
                }
                if ("NOT_STARTED".equals(order.getPreparationStatus())) {
                    result.add("START");
                    result.add("REJECT");
                } else if ("PREPARING".equals(order.getPreparationStatus())) {
                    result.add("READY");
                }
            }
            if (OrderStatus.READY_FOR_RECEIPT.equals(order.getStatus())) {
                if (promiseEnrolled
                        && "DELIVERY".equals(order.getFulfillmentMode())
                        && Set.of("WAIT_DISPATCH", "DELIVERING")
                                .contains(order.getDeliveryStatus())) {
                    result.add("UPDATE_ESTIMATE");
                }
                if ("WAIT_DISPATCH".equals(order.getDeliveryStatus())) {
                    result.add("DISPATCH");
                }
                if ("DELIVERING".equals(order.getDeliveryStatus())) {
                    result.add("DELIVER");
                }
                if ("WAIT_PICKUP".equals(order.getDeliveryStatus())
                        && Integer.valueOf(0).equals(order.getOpenIssueCount())) {
                    result.add("PICKUP");
                }
            }
        } else if ("USER".equals(role) && OrderStatus.READY_FOR_RECEIPT.equals(order.getStatus())) {
            if ("WAIT_PICKUP".equals(order.getDeliveryStatus())) {
                result.add("REISSUE_CODE");
            }
            if ("DELIVERY".equals(order.getFulfillmentMode())
                    && "DELIVERED".equals(order.getDeliveryStatus())
                    && Integer.valueOf(0).equals(order.getOpenIssueCount())) {
                result.add("CONFIRM");
            }
        }
        return List.copyOf(result);
    }
}
