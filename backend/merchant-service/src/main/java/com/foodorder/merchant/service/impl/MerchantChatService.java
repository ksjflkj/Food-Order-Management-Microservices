package com.foodorder.merchant.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.Result;
import com.foodorder.common.web.PageSupport;
import com.foodorder.merchant.client.OrderInternalClient;
import com.foodorder.merchant.client.dto.MerchantChatOrderDTO;
import com.foodorder.merchant.client.dto.NotificationCreateDTO;
import com.foodorder.merchant.config.MerchantChatProperties;
import com.foodorder.merchant.dto.MerchantChatCreateDTO;
import com.foodorder.merchant.dto.MerchantChatSendDTO;
import com.foodorder.merchant.entity.Merchant;
import com.foodorder.merchant.entity.MerchantChatConversation;
import com.foodorder.merchant.entity.MerchantChatMessage;
import com.foodorder.merchant.vo.MerchantContactVO;
import com.foodorder.merchant.vo.MerchantChatConversationVO;
import com.foodorder.merchant.vo.MerchantChatMessageVO;
import jakarta.annotation.PostConstruct;
import org.springframework.jdbc.core.BeanPropertyRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

@Service
public class MerchantChatService {
    private static final BeanPropertyRowMapper<Merchant> SHOP =
            BeanPropertyRowMapper.newInstance(Merchant.class);
    private static final BeanPropertyRowMapper<MerchantChatConversation> CONVERSATION =
            BeanPropertyRowMapper.newInstance(MerchantChatConversation.class);
    private static final BeanPropertyRowMapper<MerchantChatMessage> MESSAGE =
            BeanPropertyRowMapper.newInstance(MerchantChatMessage.class);
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final MerchantChatProperties properties;
    private final OrderInternalClient orders;
    private final MerchantNotificationPublisher notifications;
    private final MerchantChatRateLimiter limits;
    private final MerchantChatDispatch dispatch;
    private boolean schemaReady;

    public MerchantChatService(
            JdbcTemplate jdbc,
            PlatformTransactionManager manager,
            MerchantChatProperties properties,
            OrderInternalClient orders,
            MerchantNotificationPublisher notifications,
            MerchantChatRateLimiter limits,
            MerchantChatDispatch dispatch) {
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(manager);
        this.transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.transactions.setTimeout(5);
        this.properties = properties;
        this.orders = orders;
        this.notifications = notifications;
        this.limits = limits;
        this.dispatch = dispatch;
    }

    @PostConstruct
    public void validateSchema() {
        schemaReady =
                Long.valueOf(2)
                        .equals(
                                jdbc.queryForObject(
                                        "SELECT COUNT(*) FROM information_schema.TABLES "
                                                + "WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME IN ('merchant_chat_conversation','merchant_chat_message')",
                                        Long.class));
        if ((properties.isCreateEnabled() || properties.isSendEnabled()) && !schemaReady) {
            throw new IllegalStateException("启用商家聊天前必须完成聊天迁移及发布检查");
        }
    }

    public MerchantContactVO contact(long merchantId) {
        Merchant shop = shop(merchantId, false);
        boolean available =
                schemaReady
                        && properties.isCreateEnabled()
                        && properties.isSendEnabled()
                        && Integer.valueOf(1).equals(shop.getStatus());
        return new MerchantContactVO(
                shop.getId(),
                shop.getShopName(),
                shop.getPhone(),
                available,
                available ? null : "在线聊天暂未开放");
    }

    public MerchantContactVO publicContact(long merchantId) {
        require(Integer.valueOf(1).equals(shop(merchantId, false).getStatus()), 404, "商家不存在或已下线");
        return contact(merchantId);
    }

    public MerchantChatConversationVO create(long actor, String role, MerchantChatCreateDTO input) {
        side(role, "USER");
        ready();
        MerchantChatOrderDTO order = null;
        if (input.orderId() != null) {
            Result<MerchantChatOrderDTO> result =
                    orders.chatContext(input.orderId(), actor, input.merchantId());
            require(
                    result != null && result.getCode() == 200 && result.getData() != null,
                    503,
                    "订单关联验证暂不可用");
            order = result.getData();
            require(
                    Objects.equals(order.merchantId(), input.merchantId())
                            && Objects.equals(order.orderId(), input.orderId()),
                    403,
                    "订单不属于该门店");
        }
        MerchantChatOrderDTO verified = order;
        long id =
                transactions.execute(
                        status -> {
                            Merchant shop = shop(input.merchantId(), true);
                            require(
                                    Integer.valueOf(1).equals(shop.getStatus()),
                                    403,
                                    "门店已停用，不能新建咨询");
                            require(!Objects.equals(shop.getUserId(), actor), 409, "不能与自己的门店建立咨询");
                            String key =
                                    verified == null ? "GENERAL" : "ORDER:" + verified.orderId();
                            List<Long> existing =
                                    jdbc.queryForList(
                                            "SELECT id FROM merchant_chat_conversation "
                                                    + "WHERE customer_id=? AND merchant_id=? AND merchant_owner_id=? AND context_key=?",
                                            Long.class,
                                            actor,
                                            shop.getId(),
                                            shop.getUserId(),
                                            key);
                            if (!existing.isEmpty()) return existing.getFirst();
                            require(
                                    properties.isCreateEnabled() && properties.isSendEnabled(),
                                    503,
                                    "在线聊天暂未开放");
                            // 门店锚点串行化创建和限额，跨实例不依赖进程内锁。
                            limits.acquire(actor, shop.getId(), true);
                            jdbc.update(
                                    "INSERT INTO merchant_chat_conversation(customer_id,merchant_id,merchant_owner_id,customer_receiver_type,"
                                            + "context_key,order_id,order_no) VALUES(?,?,?,?,?,?,?)",
                                    actor,
                                    shop.getId(),
                                    shop.getUserId(),
                                    role,
                                    key,
                                    verified == null ? null : verified.orderId(),
                                    verified == null ? null : verified.orderNo());
                            return jdbc.queryForObject(
                                    "SELECT id FROM merchant_chat_conversation WHERE customer_id=? AND merchant_id=? "
                                            + "AND merchant_owner_id=? AND context_key=?",
                                    Long.class,
                                    actor,
                                    shop.getId(),
                                    shop.getUserId(),
                                    key);
                        });
        return conversation(actor, role, "USER", id);
    }

    public List<MerchantChatConversationVO> list(
            long actor,
            String role,
            String scope,
            Long beforeId,
            Long merchantId,
            boolean unreadOnly) {
        String side = side(role, scope);
        if (!schemaReady) return List.of();
        if (merchantId != null && "MERCHANT".equals(side)) {
            require(Objects.equals(shop(merchantId, false).getUserId(), actor), 403, "无权查看该门店");
        }
        String access =
                "USER".equals(side)
                        ? "c.customer_id=?"
                        : "c.merchant_owner_id=? AND m.user_id=c.merchant_owner_id";
        String read = "USER".equals(side) ? "c.user_read_seq" : "c.merchant_read_seq";
        List<ConversationListRow> rows =
                jdbc.query(
                        "SELECT c.*, m.shop_name, "
                                + "(m.status=1 AND m.user_id=c.merchant_owner_id) AS shop_available "
                                + "FROM merchant_chat_conversation c JOIN merchant m ON m.id=c.merchant_id "
                                + "WHERE "
                                + access
                                + " AND c.id<? AND (? IS NULL OR c.merchant_id=?) "
                                + (unreadOnly
                                        ? "AND EXISTS(SELECT 1 FROM merchant_chat_message x WHERE x.conversation_id=c.id AND x.seq>"
                                                + read
                                                + " AND x.sender_side<>?) "
                                        : "")
                                + "ORDER BY c.id DESC LIMIT 51",
                        (rs, rowNum) ->
                                new ConversationListRow(
                                        CONVERSATION.mapRow(rs, rowNum),
                                        rs.getString("shop_name"),
                                        rs.getBoolean("shop_available")),
                        unreadOnly
                                ? new Object[] {
                                    actor, cursor(beforeId), merchantId, merchantId, side
                                }
                                : new Object[] {actor, cursor(beforeId), merchantId, merchantId});
        Map<Long, Long> unreadCounts = unreadCounts(rows, side, read);
        return rows.stream()
                .map(
                        row ->
                                view(
                                        row.conversation(),
                                        row.shopName(),
                                        side,
                                        row.shopAvailable(),
                                        unreadCounts.getOrDefault(row.conversation().getId(), 0L)))
                .toList();
    }

    private Map<Long, Long> unreadCounts(
            List<ConversationListRow> rows, String side, String readColumn) {
        if (rows.isEmpty()) return Map.of();
        // 只聚合当前至多 51 个会话，避免逐行回查；权限和未读筛选仍先于分页。
        List<Object> args = new ArrayList<>(rows.size() + 1);
        rows.forEach(row -> args.add(row.conversation().getId()));
        args.add(side);
        String placeholders = String.join(",", Collections.nCopies(rows.size(), "?"));
        return jdbc.query(
                """
                SELECT x.conversation_id, COUNT(*) AS unread_count
                FROM merchant_chat_message x
                JOIN merchant_chat_conversation c ON c.id=x.conversation_id
                WHERE c.id IN (%s) AND x.seq>%s AND x.sender_side<>?
                GROUP BY x.conversation_id
                """
                        .formatted(placeholders, readColumn),
                rs -> {
                    Map<Long, Long> counts = new HashMap<>();
                    while (rs.next())
                        counts.put(rs.getLong("conversation_id"), rs.getLong("unread_count"));
                    return counts;
                },
                args.toArray());
    }

    private record ConversationListRow(
            MerchantChatConversation conversation, String shopName, boolean shopAvailable) {}

    public MerchantChatConversationVO conversation(long actor, String role, String scope, long id) {
        return readWithAccess(
                actor,
                role,
                scope,
                id,
                row -> view(row, shop(row.getMerchantId(), false), side(role, scope)));
    }

    public List<MerchantChatMessageVO> messages(
            long actor, String role, String scope, long id, Long after, Long before, Long size) {
        require(after == null || before == null, 400, "历史游标和新增游标不能同时使用");
        long limit = PageSupport.size(size == null ? 50L : size);
        return readWithAccess(
                actor,
                role,
                scope,
                id,
                row -> {
                    if (after != null) {
                        require(after >= 0, 400, "消息游标无效");
                        return jdbc
                                .query(
                                        "SELECT * FROM merchant_chat_message WHERE conversation_id=? AND seq>? ORDER BY seq ASC LIMIT ?",
                                        MESSAGE,
                                        id,
                                        after,
                                        limit)
                                .stream()
                                .map(MerchantChatVoMapper.INSTANCE::message)
                                .toList();
                    }
                    List<MerchantChatMessageVO> rows =
                            jdbc
                                    .query(
                                            "SELECT * FROM merchant_chat_message WHERE conversation_id=? AND seq<? ORDER BY seq DESC LIMIT ?",
                                            MESSAGE,
                                            id,
                                            cursor(before),
                                            limit)
                                    .stream()
                                    .map(MerchantChatVoMapper.INSTANCE::message)
                                    .toList();
                    return rows.reversed();
                });
    }

    public MerchantChatMessageVO byRequest(
            long actor, String role, String scope, long id, String requestNo) {
        return readWithAccess(
                actor,
                role,
                scope,
                id,
                row ->
                        find(id, actor, side(role, scope), requestNo).stream()
                                .findFirst()
                                .map(MerchantChatVoMapper.INSTANCE::message)
                                .orElse(null));
    }

    public MerchantChatMessageVO send(
            long actor, String role, String scope, long id, MerchantChatSendDTO input) {
        String side = side(role, scope);
        // 门店始终先于会话加锁；先查会话仅用于找到不可变的门店锚点。
        MerchantChatConversation initial = load(id, false);
        return transactions.execute(
                status -> {
                    Merchant shop = shop(initial.getMerchantId(), true);
                    MerchantChatConversation c = access(actor, role, scope, id, true);
                    String digest = digest(input.body());
                    List<MerchantChatMessage> existing = find(id, actor, side, input.requestNo());
                    if (!existing.isEmpty()) {
                        require(
                                existing.getFirst().getRequestDigest().equals(digest),
                                409,
                                "原请求号已绑定其他消息");
                        return MerchantChatVoMapper.INSTANCE.message(existing.getFirst());
                    }
                    require(properties.isSendEnabled(), 503, "聊天发送暂未开放，已有消息仍可查阅");
                    require(
                            Integer.valueOf(1).equals(shop.getStatus())
                                    && Objects.equals(shop.getUserId(), c.getMerchantOwnerId()),
                            409,
                            "门店已停用或接待账号已变更，当前会话仅可查阅");
                    require(
                            input.body() != null
                                    && !input.body().isBlank()
                                    && input.body().length() <= 1000,
                            400,
                            "消息需为1至1000个字符");
                    limits.acquire(actor, c.getMerchantId(), false);
                    long seq = c.getLastSeq() + 1;
                    jdbc.update(
                            "INSERT INTO merchant_chat_message(conversation_id,seq,sender_side,sender_user_id,request_no,request_digest,body) VALUES(?,?,?,?,?,?,?)",
                            id,
                            seq,
                            side,
                            actor,
                            input.requestNo(),
                            digest,
                            input.body());
                    jdbc.update(
                            "UPDATE merchant_chat_conversation SET last_seq=?,update_time=CURRENT_TIMESTAMP(6) WHERE id=?",
                            seq,
                            id);
                    MerchantChatMessage message =
                            find(id, actor, side, input.requestNo()).getFirst();
                    NotificationCreateDTO notice = new NotificationCreateDTO();
                    boolean toMerchant = "USER".equals(side);
                    notice.setReceiverType(toMerchant ? "MERCHANT" : c.getCustomerReceiverType());
                    notice.setReceiverId(toMerchant ? c.getMerchantOwnerId() : c.getCustomerId());
                    notice.setCategory("MERCHANT_CHAT");
                    notice.setBizType(toMerchant ? "MERCHANT_CHAT_MERCHANT" : "MERCHANT_CHAT_USER");
                    notice.setBizId(id);
                    notice.setTitle("新的商家聊天消息");
                    notice.setContent("有新的消息，请进入会话查看。");
                    notice.setLevel("INFO");
                    notice.setRequestNo(
                            "merchant-chat:"
                                    + message.getId()
                                    + ":"
                                    + notice.getReceiverType()
                                    + ":"
                                    + notice.getReceiverId());
                    notifications.enqueue(notice);
                    dispatch.afterCommit();
                    return MerchantChatVoMapper.INSTANCE.message(message);
                });
    }

    public void read(long actor, String role, String scope, long id, long seq) {
        String side = side(role, scope);
        MerchantChatConversation initial = load(id, false);
        transactions.executeWithoutResult(
                status -> {
                    shop(initial.getMerchantId(), true);
                    MerchantChatConversation c = access(actor, role, scope, id, true);
                    require(
                            seq >= 0
                                    && seq <= c.getLastSeq()
                                    && (seq == 0
                                            || count(
                                                            "SELECT COUNT(*) FROM merchant_chat_message WHERE conversation_id=? AND seq=?",
                                                            id,
                                                            seq)
                                                    == 1),
                            400,
                            "已读序号无效");
                    String column = "USER".equals(side) ? "user_read_seq" : "merchant_read_seq";
                    jdbc.update(
                            "UPDATE merchant_chat_conversation SET "
                                    + column
                                    + "=GREATEST("
                                    + column
                                    + ",?) WHERE id=?",
                            seq,
                            id);
                });
    }

    public long unread(long actor, String role, String scope) {
        String side = side(role, scope);
        if (!schemaReady) return 0;
        String access =
                "USER".equals(side)
                        ? "c.customer_id=?"
                        : "c.merchant_owner_id=? AND m.user_id=c.merchant_owner_id";
        String read = "USER".equals(side) ? "c.user_read_seq" : "c.merchant_read_seq";
        return count(
                "SELECT COUNT(*) FROM merchant_chat_message x JOIN merchant_chat_conversation c ON c.id=x.conversation_id "
                        + "JOIN merchant m ON m.id=c.merchant_id WHERE "
                        + access
                        + " AND x.seq>"
                        + read
                        + " AND x.sender_side<>?",
                actor,
                side);
    }

    public boolean mayDeliver(String bizType, long id, Long recipient) {
        if (!schemaReady) return false;
        MerchantChatConversation c = load(id, false);
        if ("MERCHANT_CHAT_USER".equals(bizType))
            return Objects.equals(c.getCustomerId(), recipient);
        return Objects.equals(c.getMerchantOwnerId(), recipient)
                && Objects.equals(shop(c.getMerchantId(), false).getUserId(), recipient);
    }

    private MerchantChatConversation access(
            long actor, String role, String scope, long id, boolean lock) {
        String side = side(role, scope);
        MerchantChatConversation c = load(id, lock);
        Merchant m = shop(c.getMerchantId(), false);
        require(
                "USER".equals(side)
                        ? c.getCustomerId() == actor
                        : c.getMerchantOwnerId() == actor && Objects.equals(m.getUserId(), actor),
                403,
                "无权访问该会话");
        return c;
    }

    public com.foodorder.merchant.vo.PickupChatEvidenceVO pickupEvidence(
            long actor,
            String role,
            long orderId,
            long merchantId,
            long customerId,
            long conversationId,
            Long messageId) {
        require(
                actor > 0 && ("MERCHANT".equals(role) || "USER".equals(role)),
                403,
                "仅原会话参与者可引用聊天证据");
        return readWithAccess(
                actor,
                role,
                role,
                conversationId,
                c -> {
                    boolean permitted =
                            Objects.equals(c.getOrderId(), orderId)
                                    && Objects.equals(c.getMerchantId(), merchantId)
                                    && Objects.equals(c.getCustomerId(), customerId)
                                    && Objects.equals(
                                            shop(merchantId, false).getUserId(),
                                            c.getMerchantOwnerId())
                                    && (messageId == null
                                            || count(
                                                            "SELECT COUNT(*) FROM merchant_chat_message WHERE id=? AND conversation_id=?",
                                                            messageId,
                                                            conversationId)
                                                    == 1);
                    return new com.foodorder.merchant.vo.PickupChatEvidenceVO(
                            orderId, merchantId, customerId, conversationId, messageId, permitted);
                });
    }

    private <T> T readWithAccess(
            long actor,
            String role,
            String scope,
            long id,
            Function<MerchantChatConversation, T> query) {
        side(role, scope);
        MerchantChatConversation initial = load(id, false);
        return transactions.execute(
                status -> {
                    // 权限检查和正文读取期间固定门店归属，避免接待账号变更夹在两次查询之间。
                    shop(initial.getMerchantId(), true);
                    return query.apply(access(actor, role, scope, id, false));
                });
    }

    private MerchantChatConversation load(long id, boolean lock) {
        ready();
        List<MerchantChatConversation> rows =
                jdbc.query(
                        "SELECT * FROM merchant_chat_conversation WHERE id=?"
                                + (lock ? " FOR UPDATE" : ""),
                        CONVERSATION,
                        id);
        require(!rows.isEmpty(), 404, "会话不存在");
        return rows.getFirst();
    }

    private Merchant shop(long id, boolean lock) {
        List<Merchant> rows =
                jdbc.query(
                        "SELECT id,user_id,shop_name,phone,status FROM merchant WHERE id=?"
                                + (lock ? " FOR UPDATE" : ""),
                        SHOP,
                        id);
        require(!rows.isEmpty(), 404, "商家联系信息不可用");
        return rows.getFirst();
    }

    private MerchantChatConversationVO view(MerchantChatConversation c, Merchant m, String side) {
        return view(
                c,
                m.getShopName(),
                side,
                Integer.valueOf(1).equals(m.getStatus())
                        && Objects.equals(m.getUserId(), c.getMerchantOwnerId()),
                count(
                        "SELECT COUNT(*) FROM merchant_chat_message WHERE conversation_id=? AND seq>? AND sender_side<>?",
                        c.getId(),
                        "USER".equals(side) ? c.getUserReadSeq() : c.getMerchantReadSeq(),
                        side));
    }

    private MerchantChatConversationVO view(
            MerchantChatConversation c,
            String shopName,
            String side,
            boolean shopAvailable,
            long unreadCount) {
        MerchantChatConversationVO vo = MerchantChatVoMapper.INSTANCE.conversation(c);
        vo.setShopName(shopName);
        vo.setActorSide(side);
        vo.setSendAllowed(properties.isSendEnabled() && shopAvailable);
        vo.setUnreadCount(unreadCount);
        return vo;
    }

    private List<MerchantChatMessage> find(long id, long actor, String side, String requestNo) {
        return jdbc.query(
                "SELECT * FROM merchant_chat_message WHERE conversation_id=? AND sender_user_id=? AND sender_side=? AND request_no=?",
                MESSAGE,
                id,
                actor,
                side,
                requestNo);
    }

    private long count(String sql, Object... args) {
        return Objects.requireNonNull(jdbc.queryForObject(sql, Long.class, args));
    }

    private void ready() {
        require(schemaReady, 503, "在线聊天暂未开放");
    }

    private static long cursor(Long value) {
        require(value == null || value > 0, 400, "游标无效");
        return value == null ? Long.MAX_VALUE : value;
    }

    private static String side(String role, String scope) {
        require("USER".equals(role) || "MERCHANT".equals(role), 403, "当前身份无权访问商家聊天");
        require("USER".equals(scope) || "MERCHANT".equals(scope), 400, "会话范围无效");
        require(!"MERCHANT".equals(scope) || "MERCHANT".equals(role), 403, "需要商家身份");
        return scope;
    }

    private static String digest(String body) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(body.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void require(boolean condition, int code, String message) {
        if (!condition) throw new BusinessException(code, message);
    }
}
