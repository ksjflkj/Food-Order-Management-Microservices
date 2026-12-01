package com.foodorder.file.client.dto;

/** 只用于内部权限协议，禁止作为公开响应或日志内容。 */
public record EvidencePermitDTO(Long fileId,String storageKey,String status,String contentType,Long byteSize,String contentSha256) {}
