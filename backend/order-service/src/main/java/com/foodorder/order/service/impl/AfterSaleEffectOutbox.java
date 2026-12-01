package com.foodorder.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.order.entity.OrderAfterSaleEffect;
import com.foodorder.order.mapper.OrderAfterSaleEffectMapper;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;

/** 调用方先锁订单锚点；同一个效果只能绑定一份不可变参数。 */
@Component
public class AfterSaleEffectOutbox {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final OrderAfterSaleEffectMapper effects;

    public AfterSaleEffectOutbox(OrderAfterSaleEffectMapper effects) {
        this.effects = effects;
    }

    public void enqueue(
            Long orderId,
            Long saleId,
            String saleNo,
            String kind,
            Object payload,
            LocalDateTime now) {
        String encoded = encode(payload);
        OrderAfterSaleEffect previous =
                effects.selectOne(
                        new LambdaQueryWrapper<OrderAfterSaleEffect>()
                                .eq(OrderAfterSaleEffect::getOrderId, orderId)
                                .eq(OrderAfterSaleEffect::getAfterSaleId, saleId)
                                .eq(OrderAfterSaleEffect::getEffectKind, kind)
                                .last("FOR UPDATE"));
        if (previous != null) {
            if (!previous.getPayloadJson().equals(encoded))
                throw new IllegalStateException("After-sale effect payload changed");
            return;
        }
        OrderAfterSaleEffect effect = new OrderAfterSaleEffect();
        effect.setOrderId(orderId);
        effect.setAfterSaleId(saleId);
        effect.setEffectKind(kind);
        effect.setRequestNo(requestNo(saleNo, kind));
        effect.setPayloadJson(encoded);
        effect.setStatus("PENDING");
        effect.setRetryCount(0);
        effect.setCreateTime(now);
        effect.setUpdateTime(now);
        if (effects.insert(effect) != 1)
            throw new IllegalStateException("After-sale effect was not saved");
    }

    public static String requestNo(String source, String kind) {
        try {
            return "ASFX_"
                    + HexFormat.of()
                            .formatHex(
                                    MessageDigest.getInstance("SHA-256")
                                            .digest(
                                                    encode(List.of(source, kind))
                                                            .getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    static String encode(Object value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (Exception ex) {
            throw new IllegalStateException("Invalid effect payload", ex);
        }
    }

    static <T> T decode(String value, Class<T> type) {
        try {
            return JSON.readValue(value, type);
        } catch (Exception ex) {
            throw new IllegalStateException("Invalid stored effect payload", ex);
        }
    }
}
