package com.foodorder.file.vo;

/** 公开响应不包含存储键、内容摘要和未经鉴权的静态地址。 */
public record EvidenceFileVO(Long fileId,String contentType,Long byteSize,String status) {}
