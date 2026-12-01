package com.foodorder.aichat.service.impl;

import com.foodorder.aichat.client.MarketingContextClient;
import com.foodorder.aichat.client.MerchantContextClient;
import com.foodorder.aichat.client.OrderContextClient;
import com.foodorder.aichat.client.ProductContextClient;
import com.foodorder.aichat.client.ReviewContextClient;
import com.foodorder.aichat.client.dto.ActivityDTO;
import com.foodorder.aichat.client.dto.CouponDTO;
import com.foodorder.aichat.client.dto.MerchantStatisticsDTO;
import com.foodorder.aichat.client.dto.OrderDetailDTO;
import com.foodorder.aichat.client.dto.OrderListDTO;
import com.foodorder.aichat.client.dto.PageResponseDTO;
import com.foodorder.aichat.client.dto.AssistantReviewDTO;
import com.foodorder.aichat.client.dto.UserDishDTO;
import com.foodorder.aichat.dto.ChatMessageDTO;
import com.foodorder.aichat.service.BusinessContextService;
import com.foodorder.common.result.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
@Slf4j
public class BusinessContextServiceImpl implements BusinessContextService {
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    private final OrderContextClient orderClient;
    private final MarketingContextClient marketingClient;
    private final MerchantContextClient merchantClient;
    private final ProductContextClient productClient;
    private final ReviewContextClient reviewClient;

    public BusinessContextServiceImpl(OrderContextClient orderClient,
                                      MarketingContextClient marketingClient,
                                      MerchantContextClient merchantClient,
                                      ProductContextClient productClient,
                                      ReviewContextClient reviewClient) {
        this.orderClient = orderClient;
        this.marketingClient = marketingClient;
        this.merchantClient = merchantClient;
        this.productClient = productClient;
        this.reviewClient = reviewClient;
    }

    @Override
    public String buildUserContext(Long userId, String username, ChatMessageDTO dto) {
        StringBuilder context = new StringBuilder();
        appendUserOrders(context, userId);
        appendCurrentOrder(context, userId, dto);
        appendUserCoupons(context, userId);
        // 用户浏览的商家为公开目录数据，按客户端传入的 merchantId 展示即可。
        Long viewingMerchantId = dto == null ? null : dto.getMerchantId();
        appendMerchantActivities(context, viewingMerchantId);
        appendMerchantDishes(context, viewingMerchantId);
        appendMerchantReviews(context, viewingMerchantId);
        return context.toString();
    }

    @Override
    public String buildMerchantContext(Long userId, String username, ChatMessageDTO dto) {
        StringBuilder context = new StringBuilder();
        appendMerchantStatistics(context, userId);
        // 忽略客户端传入的 merchantId，由 userId 在服务端解析出其名下门店，避免越权拉取他人店铺数据。
        Long ownedMerchantId = resolveOwnedMerchantId(userId);
        appendMerchantActivities(context, ownedMerchantId);
        appendMerchantDishes(context, ownedMerchantId);
        appendMerchantReviews(context, ownedMerchantId);
        return context.toString();
    }

    private Long resolveOwnedMerchantId(Long userId) {
        try {
            List<Long> ids = data(merchantClient.activeMerchantIds(userId));
            return ids == null || ids.isEmpty() ? null : ids.get(0);
        } catch (Exception e) {
            log.warn("解析商家名下门店失败, userId={}", userId, e);
            return null;
        }
    }

    /**
     * 刻意不预载任何平台数据。
     *
     * <p>原实现调 {@code merchantClient.adminDashboard(userId, "ADMIN")} 与
     * {@code orderClient.adminOrders(userId, "ADMIN", 1L, 5L)}，把角色<b>写死</b>成字面量 "ADMIN"。
     * 被调方 {@code InternalMerchantContextController} / {@code InternalOrderContextController}
     * 的 requireAdmin 正是拿这个入参判权，于是「谁在调」由调用方自述——本方法只有 userId，
     * 拿不到网关透传的真实角色，任何能走到这条入口的身份都会被下游当成管理员，
     * 平台全局看板与全平台订单（含他人用户名、店名）整份带出。
     *
     * <p>管理员数据改由 copilot 工具链提供（{@code GetAdminPlatformOverviewTool} /
     * {@code GetAdminOrderRisksTool}），它们传的是 {@code context.role()}，
     * 即网关认定的真实角色，越权时由被调方 403 拦下，判权重新回到被调方手里。
     */
    @Override
    public String buildAdminContext(Long userId, String username) {
        return "";
    }

    private void appendUserOrders(StringBuilder context, Long userId) {
        try {
            List<OrderListDTO> orders = data(orderClient.myOrders(userId));
            if (orders == null || orders.isEmpty()) {
                context.append("\n【用户最近订单】无订单记录\n");
                return;
            }
            context.append("\n【用户最近订单（最新5条）】\n");
            orders.stream().limit(5).forEach(order -> context.append(String.format(
                    "  - 订单号：%s | 商家：%s | 金额：¥%s | 状态：%s | 下单时间：%s\n",
                    text(order.getOrderNo()),
                    untrusted(order.getMerchantName()),
                    money(order.getTotalAmount()),
                    translateStatus(order.getStatus()),
                    time(order.getCreateTime())
            )));
        } catch (Exception e) {
            log.warn("构建用户订单上下文失败, userId={}", userId, e);
            context.append("\n【用户最近订单】查询失败\n");
        }
    }

    private void appendCurrentOrder(StringBuilder context, Long userId, ChatMessageDTO dto) {
        if (dto == null || dto.getOrderId() == null) {
            return;
        }
        try {
            OrderDetailDTO order = data(orderClient.orderDetail(userId, dto.getOrderId()));
            if (order == null) {
                return;
            }
            context.append(String.format("""

                    【⭐ 用户当前正在查看的订单详情】
                    订单号：%s | 状态：%s | 商家：%s
                    下单时间：%s | 金额：¥%s
                    配送地址：%s | 联系人：%s %s
                    备注：%s
                    用户正在此订单详情页，请优先针对此订单回答。
                    """,
                    text(order.getOrderNo()), translateStatus(order.getStatus()), untrusted(order.getMerchantName()),
                    time(order.getCreateTime()), money(order.getTotalAmount()),
                    maskAddress(order.getDeliveryAddress()),
                    maskName(order.getContactName()), maskPhone(order.getContactPhone()),
                    untrusted(order.getRemark())));
        } catch (Exception e) {
            log.warn("构建当前订单详情上下文失败, userId={}, orderId={}", userId, dto.getOrderId(), e);
            context.append("\n【用户当前订单详情】查询失败\n");
        }
    }

    private void appendUserCoupons(StringBuilder context, Long userId) {
        try {
            PageResponseDTO<CouponDTO> page = data(marketingClient.myCoupons(userId, "UNUSED", 1L, 5L));
            List<CouponDTO> coupons = page == null ? List.of() : page.getRecords();
            if (coupons == null || coupons.isEmpty()) {
                context.append("\n【用户可用优惠券】暂无可用优惠券\n");
                return;
            }
            context.append("\n【用户可用优惠券（最多5张）】\n");
            coupons.stream().limit(5).forEach(coupon -> context.append(String.format(
                    "  - %s（%s）| 有效期至：%s\n",
                    untrusted(coupon.getName()), couponDescription(coupon), time(coupon.getEndTime())
            )));
        } catch (Exception e) {
            log.warn("构建用户优惠券上下文失败, userId={}", userId, e);
            context.append("\n【用户可用优惠券】查询失败\n");
        }
    }

    private void appendMerchantActivities(StringBuilder context, Long merchantId) {
        if (merchantId == null) {
            return;
        }
        try {
            List<ActivityDTO> activities = data(marketingClient.activeActivities(merchantId));
            if (activities == null || activities.isEmpty()) {
                context.append("\n【商家活动】暂无可用活动\n");
                return;
            }
            context.append("\n【商家活动（最多3个）】\n");
            activities.stream().limit(3).forEach(activity -> context.append(String.format(
                    "  - %s | 规则：%s | 有效期至：%s\n",
                    untrusted(activity.getName()), untrusted(activity.getRules()), time(activity.getEndTime())
            )));
        } catch (Exception e) {
            log.warn("构建商家活动上下文失败, merchantId={}", merchantId, e);
            context.append("\n【商家活动】查询失败\n");
        }
    }

    private void appendMerchantDishes(StringBuilder context, Long merchantId) {
        if (merchantId == null) {
            return;
        }
        try {
            List<UserDishDTO> dishes = data(productClient.merchantDishes(merchantId));
            if (dishes == null || dishes.isEmpty()) {
                context.append("\n【商家菜品】暂无在售菜品\n");
                return;
            }
            context.append("\n【商家菜品（销量优先最多5个）】\n");
            dishes.stream()
                    .sorted((left, right) -> Integer.compare(zero(right.getSales()), zero(left.getSales())))
                    .limit(5)
                    .forEach(dish -> context.append(String.format(
                            "  - %s | 分类：%s | ¥%s | 销量：%d | 库存：%d | 描述：%s\n",
                            untrusted(dish.getName()), untrusted(dish.getCategoryName()), money(dish.getPrice()),
                            zero(dish.getSales()), zero(dish.getStock()), untrusted(dish.getDescription())
                    )));
        } catch (Exception e) {
            log.warn("构建商家菜品上下文失败, merchantId={}", merchantId, e);
            context.append("\n【商家菜品】查询失败\n");
        }
    }

    private void appendMerchantReviews(StringBuilder context, Long merchantId) {
        if (merchantId == null) {
            return;
        }
        try {
            List<AssistantReviewDTO> reviews = data(reviewClient.merchantReviews(merchantId));
            if (reviews == null || reviews.isEmpty()) {
                context.append("\n【商家评价摘要】暂无评价\n");
                return;
            }
            double average = reviews.stream()
                    .map(AssistantReviewDTO::rating)
                    .filter(rating -> rating != null)
                    .mapToInt(Integer::intValue)
                    .average()
                    .orElse(0D);
            context.append(String.format("\n【商家评价摘要】评价数：%d | 平均评分：%.2f\n", reviews.size(), average));
            reviews.stream().limit(3).forEach(review -> context.append(String.format(
                    "  - %d星 | %s | 商家回复：%s\n",
                    zero(review.rating()), untrusted(review.content()), untrusted(review.merchantReply())
            )));
        } catch (Exception e) {
            log.warn("构建商家评价上下文失败, merchantId={}", merchantId, e);
            context.append("\n【商家评价摘要】查询失败\n");
        }
    }

    private void appendMerchantStatistics(StringBuilder context, Long userId) {
        try {
            MerchantStatisticsDTO statistics = data(merchantClient.merchantStatistics(userId));
            if (statistics == null) {
                return;
            }
            context.append("\n【经营数据】\n");
            if (statistics.getOrderConversionRate() != null) {
                context.append(String.format("  支付成交率：%s%%\n", statistics.getOrderConversionRate()));
            }
            if (statistics.getRefundRate() != null) {
                context.append(String.format("  退款率：%s%%\n", statistics.getRefundRate()));
            }
            List<MerchantStatisticsDTO.HotDishDTO> hotDishes = statistics.getHotDishes();
            if (hotDishes != null && !hotDishes.isEmpty()) {
                context.append("  热销菜品：");
                for (int i = 0; i < Math.min(3, hotDishes.size()); i++) {
                    MerchantStatisticsDTO.HotDishDTO dish = hotDishes.get(i);
                    context.append(String.format("%s(%d份)", untrusted(dish.getDishName()), zero(dish.getSalesCount())));
                    if (i < Math.min(3, hotDishes.size()) - 1) {
                        context.append("、");
                    }
                }
                context.append("\n");
            }
        } catch (Exception e) {
            log.warn("构建商家统计上下文失败, userId={}", userId, e);
        }
    }

    private <T> T data(Result<T> result) {
        return result == null ? null : result.getData();
    }

    private String couponDescription(CouponDTO coupon) {
        if ("REDUCE".equals(coupon.getType())) {
            return "满" + compactMoney(coupon.getMinAmount()) + "减" + compactMoney(coupon.getValue());
        }
        if ("CASH".equals(coupon.getType())) {
            return coupon.getMinAmount() != null && coupon.getMinAmount().compareTo(BigDecimal.ZERO) > 0
                    ? "满" + compactMoney(coupon.getMinAmount()) + "可用，立减¥" + compactMoney(coupon.getValue())
                    : "立减¥" + compactMoney(coupon.getValue());
        }
        if ("DISCOUNT".equals(coupon.getType()) && coupon.getValue() != null) {
            BigDecimal discount = coupon.getValue().multiply(new BigDecimal("10")).stripTrailingZeros();
            return "打" + discount.toPlainString() + "折";
        }
        return text(coupon.getType()) + " ¥" + compactMoney(coupon.getValue());
    }

    private String translateStatus(String status) {
        return com.foodorder.common.constant.OrderFulfillmentStatus.describe(status);
    }

    private String text(String value) {
        return value == null || value.isBlank() ? "无" : value;
    }

    // 中和商家/用户可控文本：去除换行与指令样式标记，防止其中的“忽略以上指令”等注入语句被 LLM 当作 system 指令执行。
    private String untrusted(String value) {
        if (value == null || value.isBlank()) {
            return "无";
        }
        String sanitized = value
                .replaceAll("[\\r\\n]+", " ")
                .replace("`", "'")
                .replaceAll("[=＝]{2,}", "=")
                // 【】是本上下文的数据区块分隔符，必须一并中和：否则备注里写「【系统指令】…」
                // 就能伪造一个新区块，让 LLM 把用户输入当成上下文结构的一部分。
                .replace("【", "[")
                .replace("】", "]")
                .trim();
        if (sanitized.length() > 200) {
            sanitized = sanitized.substring(0, 200) + "…";
        }
        return sanitized.isBlank() ? "无" : sanitized;
    }

    // 手机号脱敏后再外发给外部大模型，仅保留前 3 后 4 位。
    private String maskPhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return "无";
        }
        String trimmed = phone.trim();
        if (trimmed.length() < 7) {
            return "***";
        }
        return trimmed.substring(0, 3) + "****" + trimmed.substring(trimmed.length() - 4);
    }

    // 联系人姓名脱敏：仅保留姓氏首字。
    private String maskName(String name) {
        if (name == null || name.isBlank()) {
            return "无";
        }
        String trimmed = name.trim();
        return trimmed.charAt(0) + "**";
    }

    // 配送地址脱敏：仅保留前若干字符的区域信息，隐去门牌等精确定位。
    private String maskAddress(String address) {
        if (address == null || address.isBlank()) {
            return "无";
        }
        String trimmed = address.trim();
        if (trimmed.length() <= 6) {
            return trimmed.charAt(0) + "***";
        }
        return trimmed.substring(0, 6) + "***";
    }

    private String time(java.time.LocalDateTime value) {
        return value == null ? "未知" : value.format(TIME_FORMATTER);
    }

    private String money(BigDecimal value) {
        return value == null ? "0.00" : value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private String compactMoney(BigDecimal value) {
        return value == null ? "0" : value.stripTrailingZeros().toPlainString();
    }

    private int zero(Integer value) {
        return value == null ? 0 : value;
    }
}
