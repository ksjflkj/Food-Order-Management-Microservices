package com.foodorder.order.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.result.OutcomeStatus;
import com.foodorder.order.client.MerchantInternalClient;
import com.foodorder.order.config.FulfillmentExceptionProperties;
import com.foodorder.order.config.PickupCaseCapabilities;
import com.foodorder.order.config.PickupCaseProperties;
import com.foodorder.order.dto.FulfillmentCommand;
import com.foodorder.order.dto.PickupCaseInput;
import com.foodorder.order.entity.Order;
import com.foodorder.order.entity.OrderFulfillment;
import com.foodorder.order.mapper.OrderFulfillmentMapper;
import com.foodorder.order.mapper.OrderMapper;
import com.foodorder.order.vo.PickupCaseVO;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static com.foodorder.order.service.impl.FulfillmentExceptionService.require;

/** 所有写入在原订单、履约锁之后执行；聊天核验在外部预检完成。 */
@Service
@EnableConfigurationProperties(PickupCaseProperties.class)
public class PickupCaseService {
    static final Set<String> MERCHANT_ACTIONS =
            Set.of(
                    "CONTACT_PICKUP",
                    "VERIFY_PICKUP_CONTACT",
                    "PROPOSE_PICKUP_RESCHEDULE",
                    "RECORD_PICKUP_DISPOSITION");
    static final Set<String> USER_ACTIONS =
            Set.of("CONFIRM_PICKUP_RESCHEDULE", "REJECT_PICKUP_RESCHEDULE");
    static final Set<String> ADMIN_ACTIONS =
            Set.of(
                    "CONTACT_PICKUP",
                    "CLAIM_PICKUP_CASE",
                    "RELEASE_PICKUP_CASE",
                    "TAKEOVER_PICKUP_CASE",
                    "PROPOSE_PICKUP_RESCHEDULE",
                    "RECORD_PICKUP_DISPOSITION",
                    "RESTORE_PICKUP");
    private final JdbcTemplate jdbc;
    private final PickupCaseProperties properties;
    private final PickupCaseCapabilities capabilities;
    private final FulfillmentExceptionService exceptions;
    private final MerchantInternalClient merchants;
    private final Clock clock;
    private final OrderMapper orders;
    private final OrderFulfillmentMapper states;
    private final TransactionTemplate transactions;
    private final AfterSaleGuard afterSaleGuard;
    private final FulfillmentResolutionLedger resolutionLedger;

    public PickupCaseService(
            JdbcTemplate jdbc,
            PickupCaseProperties properties,
            PickupCaseCapabilities capabilities,
            FulfillmentExceptionService exceptions,
            MerchantInternalClient merchants,
            Clock clock,
            OrderMapper orders,
            OrderFulfillmentMapper states,
            PlatformTransactionManager manager,
            FulfillmentExceptionProperties exceptionProperties) {
        this(
                jdbc,
                properties,
                capabilities,
                exceptions,
                merchants,
                clock,
                orders,
                states,
                manager,
                exceptionProperties,
                null);
    }

    public PickupCaseService(
            JdbcTemplate jdbc,
            PickupCaseProperties properties,
            PickupCaseCapabilities capabilities,
            FulfillmentExceptionService exceptions,
            MerchantInternalClient merchants,
            Clock clock,
            OrderMapper orders,
            OrderFulfillmentMapper states,
            PlatformTransactionManager manager,
            FulfillmentExceptionProperties exceptionProperties,
            AfterSaleGuard afterSaleGuard) {
        this(
                jdbc,
                properties,
                capabilities,
                exceptions,
                merchants,
                clock,
                orders,
                states,
                manager,
                exceptionProperties,
                afterSaleGuard,
                null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public PickupCaseService(
            JdbcTemplate jdbc,
            PickupCaseProperties properties,
            PickupCaseCapabilities capabilities,
            FulfillmentExceptionService exceptions,
            MerchantInternalClient merchants,
            Clock clock,
            OrderMapper orders,
            OrderFulfillmentMapper states,
            PlatformTransactionManager manager,
            FulfillmentExceptionProperties exceptionProperties,
            AfterSaleGuard afterSaleGuard,
            FulfillmentResolutionLedger resolutionLedger) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.capabilities = capabilities;
        this.exceptions = exceptions;
        this.merchants = merchants;
        this.clock = clock;
        this.orders = orders;
        this.states = states;
        this.transactions = new TransactionTemplate(manager);
        this.afterSaleGuard = afterSaleGuard;
        this.resolutionLedger = resolutionLedger;
        if (properties.enrollmentEnabled() && !exceptionProperties.enrollmentEnabled())
            throw new IllegalArgumentException("Pickup enrollment requires exception enrollment");
    }

    public boolean ready() {
        return capabilities.ready();
    }

    boolean enrolled(Long id) {
        return ready() && policy(id) != null;
    }

    static boolean action(String action) {
        return MERCHANT_ACTIONS.contains(action)
                || USER_ACTIONS.contains(action)
                || ADMIN_ACTIONS.contains(action);
    }

    static boolean permitted(String role, String action) {
        if (role == null) return false;
        return switch (role) {
            case "MERCHANT" -> MERCHANT_ACTIONS.contains(action);
            case "USER" -> USER_ACTIONS.contains(action);
            case "ADMIN" -> ADMIN_ACTIONS.contains(action);
            default -> false;
        };
    }

    void initialize(Order order) {
        if (!properties.enrollmentEnabled()
                || !"PICKUP".equals(order.getFulfillmentMode())
                || !exceptions.enrolled(order.getId())) return;
        Long owner =
                jdbc.queryForObject(
                        "SELECT platform_owner_id FROM order_fulfillment_delay_policy WHERE order_id=?",
                        Long.class,
                        order.getId());
        jdbc.update(
                "INSERT INTO order_pickup_policy(order_id,rule_version,retention_seconds,reminder_seconds,max_reminders,max_contacts,max_retention_seconds,proposal_ttl_seconds,platform_owner_id) VALUES(?,?,?,?,?,?,?,?,?)",
                order.getId(),
                properties.ruleVersion(),
                properties.retention().getSeconds(),
                properties.reminderInterval().getSeconds(),
                properties.maxReminders(),
                properties.maxContacts(),
                properties.maxRetention().getSeconds(),
                properties.proposalTtl().getSeconds(),
                owner);
    }

    void afterAction(Order order, OrderFulfillment state, String action, Long actorId) {
        if (!enrolled(order.getId())) return;
        if ("READY".equals(action)) {
            var rule = policy(order.getId());
            var now = now();
            jdbc.update(
                    "INSERT INTO order_pickup_case(order_id,merchant_id,ready_at_utc,original_deadline_utc,effective_deadline_utc,merchant_receiver_id,next_reminder_at_utc,next_scan_at_utc) VALUES(?,?,?,?,?,?,?,?)",
                    order.getId(),
                    order.getMerchantId(),
                    now,
                    now.plusSeconds(rule.retentionSeconds()),
                    now.plusSeconds(rule.retentionSeconds()),
                    actorId,
                    now.plusSeconds(rule.reminderSeconds()),
                    now.plusSeconds(rule.reminderSeconds()));
            notice(
                    order,
                    "PICKUP_READY",
                    1,
                    "USER",
                    order.getUserId(),
                    "餐品已备妥",
                    "餐品保留截止已保存，请在订单查看并及时领取。取餐码有效期独立计算。");
        }
        if ("PICKUP".equals(action) && "PICKED_UP".equals(state.getDeliveryStatus())) {
            jdbc.update(
                    "UPDATE order_pickup_case SET stage='CLOSED',closed_reason='LEGAL_PICKUP',closed_at_utc=?,row_version=row_version+1,next_reminder_at_utc=NULL,next_scan_at_utc=NULL WHERE order_id=? AND stage<>'CLOSED'",
                    now(),
                    order.getId());
            finishProposals(order.getId(), "SUPERSEDED");
            invalidate(order.getId());
        } else reconcile(order, state);
    }

    /** 不依赖扫描及时运行；拒绝结果随原动作审计提交，凭据不会被消耗。 */
    String deliveryDenial(Order order, OrderFulfillment state) {
        if (!enrolled(order.getId())) return null;
        reconcile(order, state);
        var row = find(order.getId());
        if (row == null) return "自提保留案件缺失，请平台核查";
        if (!now().isBefore(row.effectiveDeadlineUtc()) || "MANUAL_REQUIRED".equals(row.stage()))
            return "餐品需平台核查后恢复交付，重新发码不能延长保留期";
        if (!"AVAILABLE".equals(row.foodStatus()) || "CLOSED".equals(row.stage())) return "餐品已不可交付";
        return null;
    }

    void reconcile(Order order, OrderFulfillment state) {
        if (!enrolled(order.getId())) return;
        var row = find(order.getId());
        if (row == null || "CLOSED".equals(row.stage())) return;
        if (resolutionLedger != null && resolutionLedger.ready()) {
            if (afterSaleGuard != null) afterSaleGuard.active(order.getId());
            resolutionLedger.discoverPickup(order.getId());
            var progress = resolutionLedger.progress(order.getId());
            if (progress != null && progress.fullRemainingRefundCompleted()) {
                jdbc.update(
                        "UPDATE order_pickup_case SET stage='CLOSED',closed_reason='FULL_REMAINING_REFUND',closed_at_utc=?,row_version=row_version+1,next_reminder_at_utc=NULL,next_scan_at_utc=NULL WHERE order_id=? AND stage<>'CLOSED'",
                        now(),
                        order.getId());
                finishProposals(order.getId(), "SUPERSEDED");
                invalidate(order.getId());
                return;
            }
        }
        // 终态文本本身不足以结案，仍等待原售后资金/数量/资源事实闭合。
        if (FulfillmentExceptionService.terminal(order.getStatus())) {
            manual(order, row, "ORDER_TERMINAL");
            return;
        }
        if (RefundStatus.isBlocking(order.getRefundStatus())
                || afterSaleGuard != null && afterSaleGuard.active(order.getId())) {
            manual(order, row, "AFTER_SALE_ACTIVE");
            return;
        }
        var rule = policy(order.getId());
        var now = now();
        var proposal = proposal(row.currentProposalId());
        if (proposal != null
                && "PENDING".equals(proposal.status())
                && !now.isBefore(proposal.expiresAtUtc())) {
            jdbc.update(
                    "UPDATE order_pickup_proposal SET status='EXPIRED',row_version=row_version+1 WHERE id=? AND status='PENDING'",
                    proposal.id());
            jdbc.update(
                    "UPDATE order_pickup_case SET current_proposal_id=NULL,row_version=row_version+1 WHERE order_id=?",
                    order.getId());
        }
        if (!now.isBefore(row.effectiveDeadlineUtc())) {
            manual(order, find(order.getId()), "RETENTION_EXPIRED");
            return;
        }
        if ("MANUAL_REQUIRED".equals(row.stage())) {
            jdbc.update(
                    "UPDATE order_pickup_case SET next_scan_at_utc=?,scan_failures=0 WHERE order_id=?",
                    now.plusMinutes(1),
                    order.getId());
            return;
        }
        if (row.nextReminderAtUtc() != null
                && !now.isBefore(row.nextReminderAtUtc())
                && row.reminderSequence() < rule.maxReminders()) {
            int sequence = row.reminderSequence() + 1;
            notice(
                    order,
                    "PICKUP_REMINDER",
                    sequence,
                    "MERCHANT",
                    row.merchantReceiverId(),
                    "自提餐品待联系领取",
                    "请登记真实联系时间、渠道和结果。聊天已读或电话登记不能代替用户改约确认。");
            var next =
                    sequence < rule.maxReminders() ? now.plusSeconds(rule.reminderSeconds()) : null;
            jdbc.update(
                    "UPDATE order_pickup_case SET stage=IF(stage='WAITING','CONTACT_DUE',stage),reminder_sequence=?,next_reminder_at_utc=?,row_version=row_version+1 WHERE order_id=?",
                    sequence,
                    next,
                    order.getId());
        }
        schedule(order.getId());
    }

    private void manual(Order order, CaseRow row, String reason) {
        if (!"MANUAL_REQUIRED".equals(row.stage())) {
            jdbc.update(
                    "UPDATE order_pickup_case SET stage='MANUAL_REQUIRED',manual_reason=?,manual_at_utc=?,row_version=row_version+1,next_reminder_at_utc=NULL WHERE order_id=?",
                    reason,
                    now(),
                    order.getId());
            notice(
                    order,
                    "PICKUP_MANUAL",
                    Math.toIntExact(find(order.getId()).rowVersion()),
                    "ADMIN",
                    policy(order.getId()).platformOwnerId(),
                    "自提案件需人工核查",
                    "请核查联系、保留期限及餐品状态。无人领取不自动核销、退款或确认收入。");
        }
        finishProposals(order.getId(), "EXPIRED");
        invalidateReminders(order.getId());
        jdbc.update(
                "UPDATE order_pickup_case SET next_scan_at_utc=?,scan_failures=0 WHERE order_id=?",
                FulfillmentExceptionService.terminal(order.getStatus())
                        ? null
                        : now().plusMinutes(1),
                order.getId());
    }

    private void schedule(Long id) {
        var row = find(id);
        var next = row.effectiveDeadlineUtc();
        if (row.nextReminderAtUtc() != null && row.nextReminderAtUtc().isBefore(next))
            next = row.nextReminderAtUtc();
        var proposal = proposal(row.currentProposalId());
        if (proposal != null
                && "PENDING".equals(proposal.status())
                && proposal.expiresAtUtc().isBefore(next)) next = proposal.expiresAtUtc();
        jdbc.update(
                "UPDATE order_pickup_case SET next_scan_at_utc=?,scan_failures=0 WHERE order_id=?",
                next,
                id);
    }

    /** 原订单授权之后、原订单加锁之前执行，超时只形成待核验记录。 */
    String preflight(Order order, String role, Long actorId, String action, PickupCaseInput input) {
        if (input == null
                || !("CONTACT_PICKUP".equals(action) && "CHAT".equals(input.channel())
                        || "VERIFY_PICKUP_CONTACT".equals(action))) return null;
        Long conversation = input.conversationId(), message = input.messageId();
        if ("VERIFY_PICKUP_CONTACT".equals(action)) {
            var contact = contact(input.contactId());
            require(
                    contact != null
                            && Objects.equals(contact.orderId(), order.getId())
                            && "CHAT".equals(contact.channel())
                            && Objects.equals(contact.actorId(), actorId)
                            && Objects.equals(contact.actorType(), role),
                    "只能重新核验本人登记的原订单聊天联系");
            conversation = contact.conversationId();
            message = contact.messageId();
        }
        require(
                "MERCHANT".equals(role) && conversation != null && conversation > 0,
                "聊天证据必须由当前会话商家参与者引用");
        try {
            var response =
                    merchants.pickupEvidence(
                            actorId,
                            role,
                            order.getId(),
                            order.getMerchantId(),
                            order.getUserId(),
                            conversation,
                            message);
            if (response != null
                    && (response.getCode() == 403
                            || response.getCode() == 404
                            || response.getCode() == 400))
                throw new BusinessException(403, "无权引用该会话或消息");
            if (response == null
                    || response.getCode() != 200
                    || response.getData() == null
                    || response.getOutcome() != null
                            && response.getOutcome() != OutcomeStatus.SUCCESS)
                return "PENDING_VERIFICATION";
            var fact = response.getData();
            if (!fact.permitted()
                    || !Objects.equals(fact.orderId(), order.getId())
                    || !Objects.equals(fact.merchantId(), order.getMerchantId())
                    || !Objects.equals(fact.customerId(), order.getUserId())
                    || !Objects.equals(fact.conversationId(), conversation)
                    || !Objects.equals(fact.messageId(), message))
                throw new BusinessException(403, "会话、消息、双方身份或订单关联不匹配");
            return "VERIFIED";
        } catch (BusinessException failure) {
            // 熔断适配层也会抛 BusinessException；技术不可用不能被当成聊天引用已被明确拒绝。
            int code = failure.getCode();
            if (code == 408 || code == 429 || code >= 500 && code < 600)
                return "PENDING_VERIFICATION";
            throw failure;
        } catch (feign.FeignException denied) {
            if (denied.status() == 403 || denied.status() == 404 || denied.status() == 400)
                throw new BusinessException(403, "无权引用该会话或消息");
            return "PENDING_VERIFICATION";
        } catch (RuntimeException unavailable) {
            return "PENDING_VERIFICATION";
        }
    }

    void handle(
            Order order,
            OrderFulfillment state,
            String role,
            Long actorId,
            String action,
            FulfillmentCommand command,
            String verification) {
        if (afterSaleGuard != null) afterSaleGuard.active(order.getId()); // 固定售后账户锁早于案件写入。
        require(enrolled(order.getId()), "该订单未采用新自提保留协议");
        var input = command.pickup();
        var row = find(order.getId());
        require(
                row != null
                        && input != null
                        && Objects.equals(row.rowVersion(), input.expectedVersion()),
                "自提案件版本已变化，请刷新");
        require(command.reason() != null && !command.reason().isBlank(), "请填写联系或处理依据");
        boolean terminal = FulfillmentExceptionService.terminal(order.getStatus());
        boolean cleanup =
                Set.of(
                                "CONTACT_PICKUP",
                                "VERIFY_PICKUP_CONTACT",
                                "RECORD_PICKUP_DISPOSITION",
                                "CLAIM_PICKUP_CASE",
                                "RELEASE_PICKUP_CASE",
                                "TAKEOVER_PICKUP_CASE")
                        .contains(action);
        require(cleanup || !terminal && !"CLOSED".equals(row.stage()), "终态仅允许追加核查记录");
        if ("ADMIN".equals(role)
                && !Set.of("CLAIM_PICKUP_CASE", "RELEASE_PICKUP_CASE", "TAKEOVER_PICKUP_CASE")
                        .contains(action))
            require(Objects.equals(row.claimedBy(), actorId), "请先认领自提案件");
        switch (action) {
            case "CLAIM_PICKUP_CASE" -> {
                require(row.claimedBy() == null, "自提案件已被认领");
                jdbc.update(
                        "UPDATE order_pickup_case SET claimed_by=? WHERE order_id=?",
                        actorId,
                        order.getId());
            }
            case "RELEASE_PICKUP_CASE" -> {
                require(Objects.equals(row.claimedBy(), actorId), "只能释放本人认领");
                jdbc.update(
                        "UPDATE order_pickup_case SET claimed_by=NULL WHERE order_id=?",
                        order.getId());
            }
            case "TAKEOVER_PICKUP_CASE" -> {
                require(
                        row.claimedBy() != null && !Objects.equals(row.claimedBy(), actorId),
                        "无需接管该案件");
                jdbc.update(
                        "UPDATE order_pickup_case SET claimed_by=? WHERE order_id=?",
                        actorId,
                        order.getId());
            }
            case "CONTACT_PICKUP" -> {
                require(
                        Set.of("PHONE", "CHAT").contains(Objects.toString(input.channel(), ""))
                                && Set.of(
                                                "NOT_REACHED",
                                                "INFORMED",
                                                "WAITING_REPLY",
                                                "USER_REQUESTED_RESCHEDULE")
                                        .contains(Objects.toString(input.contactResult(), "")),
                        "联系渠道或结果无效");
                var at = FulfillmentExceptionService.utc(input.contactedAt());
                require(
                        at != null && !at.isAfter(now()) && !at.isBefore(row.readyAtUtc()),
                        "请填写备妥后实际发生的联系时间");
                require(
                        !"PHONE".equals(input.channel())
                                || input.conversationId() == null && input.messageId() == null,
                        "电话记录不能附带未经核验的聊天引用");
                require(
                        !"CHAT".equals(input.channel())
                                || Set.of("VERIFIED", "PENDING_VERIFICATION")
                                        .contains(Objects.toString(verification, "")),
                        "聊天引用尚未核验");
                require(
                        row.contactCount() < policy(order.getId()).maxContacts()
                                || terminal
                                || "MANUAL_REQUIRED".equals(row.stage()),
                        "已达到原联系次数上限，请平台处理");
                jdbc.update(
                        "INSERT INTO order_pickup_contact(order_id,request_no,actor_type,actor_id,channel,contact_result,contacted_at_utc,conversation_id,message_id,verification_status,verified_at_utc,note,created_at_utc) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)",
                        order.getId(),
                        command.requestNo(),
                        role,
                        actorId,
                        input.channel(),
                        input.contactResult(),
                        at,
                        input.conversationId(),
                        input.messageId(),
                        "PHONE".equals(input.channel()) ? "RECORDED_ONLY" : verification,
                        "VERIFIED".equals(verification) ? now() : null,
                        command.reason().trim(),
                        now());
                jdbc.update(
                        "UPDATE order_pickup_case SET contact_count=contact_count+1,stage=IF(stage IN ('WAITING','CONTACT_DUE'),'FOLLOWING',stage) WHERE order_id=?",
                        order.getId());
                if (!terminal
                        && !"CLOSED".equals(row.stage())
                        && row.contactCount() + 1 >= policy(order.getId()).maxContacts()
                        && Set.of("NOT_REACHED", "WAITING_REPLY").contains(input.contactResult()))
                    manual(order, find(order.getId()), "CONTACTS_EXHAUSTED");
            }
            case "VERIFY_PICKUP_CONTACT" -> {
                require(
                        Set.of("VERIFIED", "PENDING_VERIFICATION")
                                .contains(Objects.toString(verification, "")),
                        "联系引用核验未执行");
                require(
                        jdbc.update(
                                        "UPDATE order_pickup_contact SET verification_status=?,verified_at_utc=? WHERE id=? AND order_id=? AND actor_type=? AND actor_id=? AND channel='CHAT'",
                                        verification,
                                        "VERIFIED".equals(verification) ? now() : null,
                                        input.contactId(),
                                        order.getId(),
                                        role,
                                        actorId)
                                == 1,
                        "联系记录不存在或无权核验");
            }
            case "PROPOSE_PICKUP_RESCHEDULE" -> {
                require(deliveryDenial(order, state) == null, "当前餐品需平台核查恢复，不能直接改约");
                var deadline = deadline(input, row, policy(order.getId()));
                require(deadline.isAfter(row.effectiveDeadlineUtc()), "改约截止必须晚于当前保留截止");
                finishProposals(order.getId(), "SUPERSEDED");
                var expires = now().plusSeconds(policy(order.getId()).proposalTtlSeconds());
                if (expires.isAfter(row.effectiveDeadlineUtc()))
                    expires = row.effectiveDeadlineUtc();
                jdbc.update(
                        "INSERT INTO order_pickup_proposal(order_id,request_no,proposed_by_type,proposed_by,proposed_deadline_utc,expires_at_utc,reason,created_at_utc) VALUES(?,?,?,?,?,?,?,?)",
                        order.getId(),
                        command.requestNo(),
                        role,
                        actorId,
                        deadline,
                        expires,
                        command.reason().trim(),
                        now());
                Long id =
                        jdbc.queryForObject(
                                "SELECT id FROM order_pickup_proposal WHERE order_id=? AND request_no=?",
                                Long.class,
                                order.getId(),
                                command.requestNo());
                jdbc.update(
                        "UPDATE order_pickup_case SET current_proposal_id=? WHERE order_id=?",
                        id,
                        order.getId());
                exceptions.notice(
                        order,
                        "PICKUP_PROPOSAL",
                        id,
                        "PICKUP_PROPOSED",
                        1,
                        "USER",
                        order.getUserId(),
                        "自提改约待本人确认",
                        "请在订单中确认或拒绝提案；联系记录和聊天已读均不代表同意。原保留截止在确认前继续生效。");
            }
            case "CONFIRM_PICKUP_RESCHEDULE", "REJECT_PICKUP_RESCHEDULE" -> {
                var proposal = proposal(input.proposalId());
                require(
                        proposal != null
                                && Objects.equals(proposal.orderId(), order.getId())
                                && Objects.equals(row.currentProposalId(), proposal.id())
                                && Objects.equals(proposal.rowVersion(), input.proposalVersion())
                                && "PENDING".equals(proposal.status())
                                && now().isBefore(proposal.expiresAtUtc()),
                        "改约提案已过期、被替换或版本已变化");
                require(deliveryDenial(order, state) == null, "原保留期已届满或餐品不可交付，请平台核查");
                var decidedAt = now();
                require(
                        jdbc.update(
                                        "UPDATE order_pickup_proposal SET status=?,row_version=row_version+1,decided_by=?,decided_at_utc=? WHERE id=? AND order_id=? AND status='PENDING' AND row_version=? AND expires_at_utc>?",
                                        action.startsWith("CONFIRM") ? "ACCEPTED" : "REJECTED",
                                        actorId,
                                        decidedAt,
                                        proposal.id(),
                                        order.getId(),
                                        input.proposalVersion(),
                                        decidedAt)
                                == 1,
                        "改约提案已过期或版本已变化");
                jdbc.update(
                        "UPDATE order_pickup_case SET current_proposal_id=NULL WHERE order_id=?",
                        order.getId());
                if (action.startsWith("CONFIRM"))
                    jdbc.update(
                            "UPDATE order_pickup_case SET effective_deadline_utc=? WHERE order_id=?",
                            proposal.proposedDeadlineUtc(),
                            order.getId());
            }
            case "RECORD_PICKUP_DISPOSITION" -> {
                require(
                        "UNDELIVERABLE".equals(input.foodDisposition())
                                && input.basis() != null
                                && !input.basis().isBlank(),
                        "请登记不可交付的餐品处置方式及依据");
                inspected(input, row);
                jdbc.update(
                        "UPDATE order_pickup_case SET food_status='UNDELIVERABLE',manual_at_utc=IF(stage='MANUAL_REQUIRED',?,manual_at_utc),manual_reason=IF(stage='MANUAL_REQUIRED','FOOD_UNDELIVERABLE',manual_reason) WHERE order_id=?",
                        now(),
                        order.getId());
                if (!"CLOSED".equals(row.stage()))
                    manual(order, find(order.getId()), "FOOD_UNDELIVERABLE");
            }
            case "RESTORE_PICKUP" -> {
                require(
                        "MANUAL_REQUIRED".equals(row.stage())
                                && !terminal
                                && "WAIT_PICKUP".equals(state.getDeliveryStatus())
                                && input.basis() != null
                                && !input.basis().isBlank(),
                        "仅平台核查后的待交付案件可恢复，请填写真实核查依据");
                require(
                        !RefundStatus.isBlocking(order.getRefundStatus())
                                && state.getOpenIssueCount() == 0,
                        "退款或履约争议尚未处理");
                inspected(input, row);
                var deadline = deadline(input, row, policy(order.getId()));
                require(
                        row.manualAtUtc() != null
                                && !FulfillmentExceptionService.utc(input.inspectedAt())
                                        .isBefore(row.manualAtUtc()),
                        "恢复交付须登记进入人工处理后实际发生的餐品核查");
                require(!deadline.isBefore(row.effectiveDeadlineUtc()), "恢复不能缩短已确认的保留期限");
                jdbc.update(
                        "UPDATE order_pickup_case SET food_status='AVAILABLE',stage='FOLLOWING',manual_reason=NULL,manual_at_utc=NULL,effective_deadline_utc=? WHERE order_id=?",
                        deadline,
                        order.getId());
                invalidate(order.getId());
                notice(
                        order,
                        "PICKUP_RESTORED",
                        Math.toIntExact(row.rowVersion() + 1),
                        "USER",
                        order.getUserId(),
                        "平台已核查并恢复自提交付",
                        "请在新的保留截止前领取。仍需有效取餐码及实际核销，原码有效期不会随恢复延长。");
            }
            default -> throw new BusinessException(400, "不支持的自提案件动作");
        }
        var after = find(order.getId());
        Long contactId =
                "CONTACT_PICKUP".equals(action)
                        ? jdbc.queryForObject(
                                "SELECT id FROM order_pickup_contact WHERE order_id=? AND request_no=?",
                                Long.class,
                                order.getId(),
                                command.requestNo())
                        : input.contactId();
        String verified =
                "CONTACT_PICKUP".equals(action) && "PHONE".equals(input.channel())
                        ? "RECORDED_ONLY"
                        : verification;
        jdbc.update(
                "INSERT INTO order_pickup_event(order_id,request_no,action,actor_type,actor_id,reason,basis,contact_id,proposal_id,verification_status,inspected_at_utc,previous_deadline_utc,new_deadline_utc,created_at_utc) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                order.getId(),
                command.requestNo(),
                action,
                role,
                actorId,
                command.reason().trim(),
                input.basis(),
                contactId,
                "PROPOSE_PICKUP_RESCHEDULE".equals(action)
                        ? after.currentProposalId()
                        : input.proposalId(),
                verified,
                FulfillmentExceptionService.utc(input.inspectedAt()),
                row.effectiveDeadlineUtc(),
                after.effectiveDeadlineUtc(),
                now());
        jdbc.update(
                "UPDATE order_pickup_case SET row_version=row_version+1 WHERE order_id=?",
                order.getId());
        if (!"CLOSED".equals(after.stage()) && !"MANUAL_REQUIRED".equals(after.stage()))
            schedule(order.getId());
    }

    private LocalDateTime deadline(PickupCaseInput input, CaseRow row, PolicyRow rule) {
        var value = FulfillmentExceptionService.utc(input.proposedDeadline());
        require(
                value != null
                        && value.isAfter(now())
                        && !value.isAfter(row.readyAtUtc().plusSeconds(rule.maxRetentionSeconds())),
                "截止超出原允许改约范围，请转人工经营裁决");
        return value;
    }

    private void inspected(PickupCaseInput input, CaseRow row) {
        var time = FulfillmentExceptionService.utc(input.inspectedAt());
        require(
                time != null && !time.isAfter(now()) && !time.isBefore(row.readyAtUtc()),
                "请登记真实餐品核查/处置时间");
    }

    private void finishProposals(Long id, String status) {
        jdbc.update(
                "UPDATE order_pickup_proposal SET status=?,row_version=row_version+1 WHERE order_id=? AND status='PENDING'",
                status,
                id);
        jdbc.update("UPDATE order_pickup_case SET current_proposal_id=NULL WHERE order_id=?", id);
    }

    private void notice(
            Order order,
            String phase,
            int sequence,
            String role,
            Long receiver,
            String title,
            String content) {
        exceptions.notice(
                order,
                "PICKUP_CASE",
                order.getId(),
                phase,
                sequence,
                role,
                receiver,
                title,
                content);
    }

    private void invalidateReminders(Long id) {
        jdbc.update(
                "UPDATE order_fulfillment_notice SET status='INVALID',claim_token=NULL,claim_until_utc=NULL WHERE order_id=? AND target_type IN ('PICKUP_CASE','PICKUP_PROPOSAL') AND phase IN ('PICKUP_REMINDER','PICKUP_READY','PICKUP_PROPOSED','PICKUP_RESTORED') AND status IN ('PENDING','PROCESSING')",
                id);
    }

    private void invalidate(Long id) {
        jdbc.update(
                "UPDATE order_fulfillment_notice SET status='INVALID',claim_token=NULL,claim_until_utc=NULL WHERE order_id=? AND target_type IN ('PICKUP_CASE','PICKUP_PROPOSAL') AND status IN ('PENDING','PROCESSING')",
                id);
    }

    boolean noticeValid(FulfillmentNoticeDispatcher.NoticeRow notice) {
        var row = find(notice.orderId());
        if (row == null || "CLOSED".equals(row.stage())) return false;
        if (!"PICKUP_MANUAL".equals(notice.phase())
                && afterSaleGuard != null
                && afterSaleGuard.active(row.orderId())) return false;
        if ("PICKUP_PROPOSAL".equals(notice.targetType())) {
            var proposal = proposal(notice.targetId());
            return proposal != null
                    && Objects.equals(proposal.orderId(), row.orderId())
                    && Objects.equals(row.currentProposalId(), proposal.id())
                    && "PENDING".equals(proposal.status())
                    && now().isBefore(proposal.expiresAtUtc())
                    && now().isBefore(row.effectiveDeadlineUtc());
        }
        if ("PICKUP_MANUAL".equals(notice.phase()))
            return "MANUAL_REQUIRED".equals(row.stage()) && row.claimedBy() == null;
        return !"MANUAL_REQUIRED".equals(row.stage())
                && "AVAILABLE".equals(row.foodStatus())
                && now().isBefore(row.effectiveDeadlineUtc())
                && (!"PICKUP_REMINDER".equals(notice.phase())
                        || Objects.equals(notice.sequenceNo(), row.reminderSequence()));
    }

    public int runTimers(int limit) {
        if (!ready() || !properties.scanEnabled()) return 0;
        int changed = 0;
        var ids =
                jdbc.queryForList(
                        "SELECT order_id FROM order_pickup_case WHERE next_scan_at_utc<=? ORDER BY next_scan_at_utc,order_id LIMIT ?",
                        Long.class,
                        now(),
                        Math.max(1, Math.min(100, limit)));
        for (Long id : ids) {
            try {
                transactions.executeWithoutResult(
                        tx -> {
                            var order = orders.lockById(id);
                            var state = states.lock(id);
                            if (order != null && state != null) reconcile(order, state);
                        });
                changed++;
            } catch (RuntimeException failure) {
                try {
                    jdbc.update(
                            "UPDATE order_pickup_case SET next_scan_at_utc=?,scan_failures=scan_failures+1 WHERE order_id=?",
                            now().plusSeconds(30),
                            id);
                } catch (RuntimeException pending) {
                    org.slf4j.LoggerFactory.getLogger(getClass())
                            .warn("自提案件退避记录待恢复，orderId={}", id);
                }
                org.slf4j.LoggerFactory.getLogger(getClass()).warn("自提案件恢复待重试，orderId={}", id);
            }
        }
        return changed;
    }

    List<String> allowed(Order order, String role, List<String> original) {
        if (!enrolled(order.getId())) return original;
        var row = find(order.getId());
        if (row == null) return original;
        var result = new ArrayList<>(original);
        boolean terminal = FulfillmentExceptionService.terminal(order.getStatus());
        if (terminal
                || !"AVAILABLE".equals(row.foodStatus())
                || "MANUAL_REQUIRED".equals(row.stage())
                || "CLOSED".equals(row.stage())
                || !now().isBefore(row.effectiveDeadlineUtc()))
            result.removeAll(List.of("PICKUP", "REISSUE_CODE"));
        if ("MERCHANT".equals(role)) {
            result.addAll(
                    List.of(
                            "CONTACT_PICKUP",
                            "VERIFY_PICKUP_CONTACT",
                            "RECORD_PICKUP_DISPOSITION"));
            if (!terminal
                    && !"MANUAL_REQUIRED".equals(row.stage())
                    && now().isBefore(row.effectiveDeadlineUtc()))
                result.add("PROPOSE_PICKUP_RESCHEDULE");
        }
        if ("ADMIN".equals(role)) {
            result.addAll(
                    List.of(
                            "CLAIM_PICKUP_CASE",
                            "RELEASE_PICKUP_CASE",
                            "TAKEOVER_PICKUP_CASE",
                            "CONTACT_PICKUP",
                            "RECORD_PICKUP_DISPOSITION"));
            if (!terminal) result.addAll(List.of("RESTORE_PICKUP", "PROPOSE_PICKUP_RESCHEDULE"));
        }
        var proposal = proposal(row.currentProposalId());
        if ("USER".equals(role)
                && !terminal
                && proposal != null
                && "PENDING".equals(proposal.status())
                && now().isBefore(proposal.expiresAtUtc())
                && now().isBefore(row.effectiveDeadlineUtc())) result.addAll(USER_ACTIONS);
        return List.copyOf(result);
    }

    PickupCaseVO view(Long id, boolean history) {
        if (!enrolled(id)) return null;
        var row = find(id);
        var mapper = PickupCaseVoMapper.INSTANCE;
        return new PickupCaseVO(
                mapper.detail(row),
                mapper.rule(policy(id)),
                history
                        ? jdbc
                                .query(
                                        "SELECT * FROM order_pickup_contact WHERE order_id=? ORDER BY id DESC LIMIT 100",
                                        new DataClassRowMapper<>(ContactRow.class),
                                        id)
                                .stream()
                                .map(mapper::contact)
                                .toList()
                        : List.of(),
                history
                        ? jdbc
                                .query(
                                        "SELECT * FROM order_pickup_proposal WHERE order_id=? ORDER BY id DESC LIMIT 100",
                                        new DataClassRowMapper<>(ProposalRow.class),
                                        id)
                                .stream()
                                .map(mapper::proposal)
                                .toList()
                        : List.of(),
                history
                        ? jdbc
                                .query(
                                        "SELECT * FROM order_pickup_event WHERE order_id=? ORDER BY id DESC LIMIT 100",
                                        new DataClassRowMapper<>(EventRow.class),
                                        id)
                                .stream()
                                .map(mapper::event)
                                .toList()
                        : List.of());
    }

    CaseRow find(Long id) {
        return one("SELECT * FROM order_pickup_case WHERE order_id=?", CaseRow.class, id);
    }

    private PolicyRow policy(Long id) {
        return one("SELECT * FROM order_pickup_policy WHERE order_id=?", PolicyRow.class, id);
    }

    private ProposalRow proposal(Long id) {
        return id == null
                ? null
                : one("SELECT * FROM order_pickup_proposal WHERE id=?", ProposalRow.class, id);
    }

    private ContactRow contact(Long id) {
        return id == null || !ready()
                ? null
                : one("SELECT * FROM order_pickup_contact WHERE id=?", ContactRow.class, id);
    }

    private <T> T one(String sql, Class<T> type, Long id) {
        var rows = jdbc.query(sql, new DataClassRowMapper<>(type), id);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC)
                .truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }

    record PolicyRow(
            Long orderId,
            String ruleVersion,
            Long retentionSeconds,
            Long reminderSeconds,
            Integer maxReminders,
            Integer maxContacts,
            Long maxRetentionSeconds,
            Long proposalTtlSeconds,
            Long platformOwnerId) {}

    record CaseRow(
            Long orderId,
            Long merchantId,
            LocalDateTime readyAtUtc,
            LocalDateTime originalDeadlineUtc,
            LocalDateTime effectiveDeadlineUtc,
            String stage,
            Long rowVersion,
            Long merchantReceiverId,
            Long claimedBy,
            Integer reminderSequence,
            LocalDateTime nextReminderAtUtc,
            Integer contactCount,
            Long currentProposalId,
            String foodStatus,
            String manualReason,
            LocalDateTime manualAtUtc,
            String closedReason,
            LocalDateTime closedAtUtc,
            LocalDateTime nextScanAtUtc,
            Integer scanFailures) {}

    record ContactRow(
            Long id,
            Long orderId,
            String requestNo,
            String actorType,
            Long actorId,
            String channel,
            String contactResult,
            LocalDateTime contactedAtUtc,
            Long conversationId,
            Long messageId,
            String verificationStatus,
            LocalDateTime verifiedAtUtc,
            String note,
            LocalDateTime createdAtUtc) {}

    record ProposalRow(
            Long id,
            Long orderId,
            String requestNo,
            String proposedByType,
            Long proposedBy,
            LocalDateTime proposedDeadlineUtc,
            LocalDateTime expiresAtUtc,
            String status,
            Long rowVersion,
            String reason,
            LocalDateTime createdAtUtc,
            Long decidedBy,
            LocalDateTime decidedAtUtc) {}

    record EventRow(
            Long id,
            Long orderId,
            String requestNo,
            String action,
            String actorType,
            Long actorId,
            String reason,
            String basis,
            Long contactId,
            Long proposalId,
            String verificationStatus,
            LocalDateTime inspectedAtUtc,
            LocalDateTime previousDeadlineUtc,
            LocalDateTime newDeadlineUtc,
            LocalDateTime createdAtUtc) {}
}
