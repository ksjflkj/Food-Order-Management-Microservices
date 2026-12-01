package com.foodorder.order.vo;

import java.time.OffsetDateTime;

/** 所有新增时间显式带偏移；缺失原承诺不表示按时，也不表示已通知。 */
public record FulfillmentPromiseVO(boolean enrolled, Integer agreementVersion, String ruleVersion, String sourceZone,
        String source, OffsetDateTime acceptedAt, OffsetDateTime promisedReadyAt, OffsetDateTime promisedDeliveryAt,
        Long estimateVersion, OffsetDateTime estimatedReadyAt, OffsetDateTime estimatedDeliveryAt) { }
