package com.foodorder.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.common.web.PageSupport;
import com.foodorder.order.config.AfterSaleCapabilities;
import com.foodorder.order.dto.AfterSaleRecoveryCommand;
import com.foodorder.order.entity.OrderAfterSaleEffect;
import com.foodorder.order.mapper.OrderAfterSaleAccountMapper;
import com.foodorder.order.mapper.OrderAfterSaleEffectMapper;
import com.foodorder.order.mapper.OrderFulfillmentMapper;
import com.foodorder.order.mapper.OrderMapper;
import com.foodorder.order.vo.AfterSaleEffectVO;
import com.foodorder.order.vo.AfterSaleRecoveryVO;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Objects;

@Service
public class AfterSaleOperationsService {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final OrderMapper orders;
    private final OrderFulfillmentMapper fulfillment;
    private final OrderAfterSaleAccountMapper accounts;
    private final OrderAfterSaleEffectMapper effects;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final boolean ready;
    private final boolean auditReady;

    public AfterSaleOperationsService(
            OrderMapper orders,
            OrderFulfillmentMapper fulfillment,
            OrderAfterSaleAccountMapper accounts,
            OrderAfterSaleEffectMapper effects,
            JdbcTemplate jdbc,
            PlatformTransactionManager manager,
            Clock clock,
            AfterSaleCapabilities capabilities) {
        this.orders = orders;
        this.fulfillment = fulfillment;
        this.accounts = accounts;
        this.effects = effects;
        this.jdbc = jdbc;
        transactions = new TransactionTemplate(manager);
        this.clock = clock;
        ready = capabilities.ready();
        auditReady =
                Integer.valueOf(1)
                        .equals(
                                jdbc.queryForObject(
                                        "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='order_after_sale_recovery_action'",
                                        Integer.class));
    }

    public Page<AfterSaleEffectVO> effects(Long orderId, Long current, Long size) {
        require(ready, 503, "独立售后能力未安装");
        require(orders.selectById(orderId) != null, 404, "订单不存在");
        var records =
                effects.selectPage(
                        new Page<>(PageSupport.current(current), PageSupport.size(size)),
                        new LambdaQueryWrapper<OrderAfterSaleEffect>()
                                .eq(OrderAfterSaleEffect::getOrderId, orderId)
                                .orderByAsc(OrderAfterSaleEffect::getId));
        var result =
                new Page<AfterSaleEffectVO>(
                        records.getCurrent(), records.getSize(), records.getTotal());
        result.setRecords(
                records.getRecords().stream().map(AfterSaleVoMapper.INSTANCE::effect).toList());
        return result;
    }

    public AfterSaleRecoveryVO resume(
            Long actorId, Long orderId, Long effectId, AfterSaleRecoveryCommand command) {
        require(ready && auditReady, 503, "人工恢复审计能力未安装");
        require(
                actorId != null
                        && actorId > 0
                        && command != null
                        && command.requestNo() != null
                        && command.requestNo().matches("[A-Za-z0-9_-]{1,64}")
                        && command.expectedRetryCount() != null
                        && command.expectedRetryCount() >= 0
                        && command.reason() != null
                        && !command.reason().isBlank()
                        && command.reason().length() <= 120,
                400,
                "恢复参数无效");
        String digest = digest(Arrays.asList(actorId, orderId, effectId, command));
        return transactions.execute(
                tx -> {
                    require(orders.lockById(orderId) != null, 404, "订单不存在");
                    require(
                            fulfillment.lock(orderId) != null && accounts.lock(orderId) != null,
                            409,
                            "原独立售后账户不存在");
                    var previous =
                            jdbc.queryForList(
                                    "SELECT request_digest,result_json FROM order_after_sale_recovery_action WHERE order_id=? AND request_no=?",
                                    orderId,
                                    command.requestNo());
                    if (!previous.isEmpty()) {
                        require(
                                digest.equals(previous.getFirst().get("request_digest")),
                                409,
                                "恢复原请求不能改变参数或操作者");
                        return decode(previous.getFirst().get("result_json").toString());
                    }
                    var effect = effects.lock(effectId);
                    require(
                            effect != null && Objects.equals(orderId, effect.getOrderId()),
                            404,
                            "原效果不存在");
                    require(
                            "MANUAL_REVIEW".equals(effect.getStatus())
                                    && effect.getClaimToken() == null
                                    && effect.getClaimUntil() == null
                                    && Objects.equals(
                                            effect.getRetryCount(), command.expectedRetryCount()),
                            409,
                            "原效果状态或次数已变化，请刷新复核");
                    var result =
                            new AfterSaleRecoveryVO(effectId, effect.getRequestNo(), "PENDING");
                    require(
                            effects.update(
                                            null,
                                            new UpdateWrapper<OrderAfterSaleEffect>()
                                                    .eq("id", effectId)
                                                    .eq("status", "MANUAL_REVIEW")
                                                    .eq("retry_count", command.expectedRetryCount())
                                                    .set("status", "PENDING")
                                                    .set("retry_count", 0)
                                                    .set("next_retry_time", null)
                                                    .set("claim_token", null)
                                                    .set("claim_until", null)
                                                    .set("last_error", null)
                                                    .set("update_time", now()))
                                    == 1,
                            409,
                            "恢复状态已变化");
                    // 审计与状态在同一个本地事务提交，原金额、负载及下游业务键保持不变。
                    require(
                            jdbc.update(
                                            """
                    INSERT INTO order_after_sale_recovery_action(order_id,effect_id,actor_id,request_no,request_digest,original_request_no,
                    previous_retry_count,previous_error,reason,result_json,create_time) VALUES(?,?,?,?,?,?,?,?,?,?,?)
                    """,
                                            orderId,
                                            effectId,
                                            actorId,
                                            command.requestNo(),
                                            digest,
                                            effect.getRequestNo(),
                                            effect.getRetryCount(),
                                            effect.getLastError(),
                                            command.reason(),
                                            encode(result),
                                            now())
                                    == 1,
                            409,
                            "恢复审计保存失败");
                    return result;
                });
    }

    private static String digest(Object value) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(encode(value).getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String encode(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (Exception ex) {
            throw new BusinessException(409, "恢复审计不能序列化");
        }
    }

    private static AfterSaleRecoveryVO decode(String value) {
        try {
            return JSON.readValue(value, AfterSaleRecoveryVO.class);
        } catch (Exception ex) {
            throw new BusinessException(409, "恢复原审计无法读取");
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), clock.getZone());
    }

    private static void require(boolean condition, int code, String message) {
        if (!condition) throw new BusinessException(code, message);
    }
}
