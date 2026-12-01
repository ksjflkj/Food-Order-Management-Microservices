package com.foodorder.order.vo;

public record EvidencePermitVO(
        Long fileId,
        String storageKey,
        String status,
        String contentType,
        Long byteSize,
        String contentSha256) {}
