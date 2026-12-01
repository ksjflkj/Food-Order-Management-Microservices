package com.foodorder.order.vo;

public record EvidenceDraftVO(
        Long fileId, String requestNo, String status, String contentType, Long byteSize) {}
