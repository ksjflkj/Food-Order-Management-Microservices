package com.foodorder.order.service.impl;

import com.foodorder.common.exception.BusinessException;
import com.foodorder.order.config.OrderFulfillmentProperties;
import com.foodorder.order.entity.OrderPickupCredential;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;

@Component
public class PickupCodeCodec {
    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private final Map<String, byte[]> keys = new HashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final String activeVersion;

    public PickupCodeCodec(OrderFulfillmentProperties properties) {
        activeVersion = properties.pickupActiveVersion();
        String previous = properties.pickupPreviousKeys();
        if (previous != null && !previous.isBlank()) {
            for (String pair : previous.split(",")) {
                String[] parts = pair.split(":", 2);
                if (parts.length != 2) {
                    throw new IllegalArgumentException(
                            "Invalid previous pickup keys configuration");
                }
                add(parts[0], parts[1]);
            }
        }
        if (properties.pickupActiveKey() != null && !properties.pickupActiveKey().isBlank()) {
            add(activeVersion, properties.pickupActiveKey());
        }
    }

    private void add(String version, String encoded) {
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(encoded);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("Pickup key must use Base64 encoding");
        }
        if (version == null
                || !version.matches("[A-Za-z0-9_-]{1,32}")
                || bytes.length < 32
                || keys.putIfAbsent(version, bytes) != null) {
            throw new IllegalArgumentException("Invalid or duplicate pickup key version");
        }
    }

    public boolean supports(String version) {
        return keys.containsKey(version);
    }

    public String requestProof(
            String version, Long orderId, Long merchantId, String requestNo, String code) {
        return HexFormat.of()
                .formatHex(
                        hmac(
                                version,
                                "request|"
                                        + orderId
                                        + "|"
                                        + merchantId
                                        + "|"
                                        + requestNo
                                        + "|"
                                        + code));
    }

    public String activeVersion() {
        if (!supports(activeVersion)) {
            throw new BusinessException(409, "自提密钥尚未配置，不能发放取餐码");
        }
        return activeVersion;
    }

    public String nonce() {
        byte[] value = new byte[32];
        random.nextBytes(value);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    public String code(Long orderId, Long merchantId, OrderPickupCredential credential) {
        byte[] digest =
                hmac(
                        credential.getKeyVersion(),
                        "code|"
                                + orderId
                                + "|"
                                + merchantId
                                + "|"
                                + credential.getGeneration()
                                + "|"
                                + credential.getNonce());
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            code.append(ALPHABET.charAt(digest[i] & 31));
        }
        return code.toString();
    }

    public String verification(
            Long orderId, Long merchantId, OrderPickupCredential credential, String code) {
        return HexFormat.of()
                .formatHex(
                        hmac(
                                credential.getKeyVersion(),
                                "verify|"
                                        + orderId
                                        + "|"
                                        + merchantId
                                        + "|"
                                        + credential.getGeneration()
                                        + "|"
                                        + credential.getNonce()
                                        + "|"
                                        + code));
    }

    public boolean matches(
            Long orderId, Long merchantId, OrderPickupCredential credential, String code) {
        if (code == null || !code.matches("[A-Z2-9]{8}")) {
            return false;
        }
        return MessageDigest.isEqual(
                credential.getVerificationDigest().getBytes(StandardCharsets.US_ASCII),
                verification(orderId, merchantId, credential, code)
                        .getBytes(StandardCharsets.US_ASCII));
    }

    private byte[] hmac(String version, String body) {
        byte[] key = keys.get(version);
        if (key == null) {
            throw new BusinessException(409, "原取餐密钥版本不可用，请联系商家处理");
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(body.getBytes(StandardCharsets.UTF_8));
        } catch (java.security.GeneralSecurityException error) {
            throw new IllegalStateException("Pickup cryptography unavailable");
        }
    }
}
