package com.foodorder.file.client.dto;

public record EvidenceUploadCommand(Long orderId,String requestNo,String contentType,Long byteSize,String contentSha256) {}
