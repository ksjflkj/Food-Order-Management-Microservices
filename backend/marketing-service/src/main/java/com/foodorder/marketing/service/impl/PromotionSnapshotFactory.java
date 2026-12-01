package com.foodorder.marketing.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.foodorder.marketing.vo.PromotionSnapshotVO;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

final class PromotionSnapshotFactory {
    private static final ObjectMapper JSON = new ObjectMapper();

    private PromotionSnapshotFactory() { }

    static PromotionSnapshotVO create(String kind, Long id, Long merchantId, BigDecimal discount, Object... facts) {
        String bearer = id == null ? "NONE" : merchantId == null ? "PLATFORM" : "MERCHANT";
        String rules = json(Arrays.asList(facts));
        String canonical = json(Arrays.asList("PROMOTION_V1", kind, id, bearer, merchantId, rules));
        return new PromotionSnapshotVO(kind, id, bearer, merchantId, discount, sha256(canonical), rules);
    }

    static String money(BigDecimal amount) {
        return amount == null ? null : amount.stripTrailingZeros().toPlainString();
    }

    static String normalizeRules(String rules) {
        // MySQL JSON 返回时会增加空白；首次结果和持久化重放使用同一紧凑表示。
        try { return JSON.writeValueAsString(JSON.readTree(rules)); }
        catch (JsonProcessingException exception) { throw new IllegalStateException("优惠快照读取失败", exception); }
    }

    private static String json(List<?> facts) {
        try { return JSON.writeValueAsString(facts); }
        catch (JsonProcessingException exception) { throw new IllegalStateException("优惠快照序列化失败", exception); }
    }

    private static String sha256(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException exception) { throw new IllegalStateException(exception); }
    }
}
