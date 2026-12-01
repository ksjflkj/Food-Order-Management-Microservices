package com.foodorder.order.service.impl;

import com.foodorder.order.vo.FulfillmentExceptionHistoryVO;
import com.foodorder.order.vo.FulfillmentExceptionQueueVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Mapper(unmappedTargetPolicy = ReportingPolicy.ERROR)
interface FulfillmentExceptionVoMapper {
    FulfillmentExceptionVoMapper INSTANCE = Mappers.getMapper(FulfillmentExceptionVoMapper.class);

    @Mapping(target = "originalDueAt", source = "originalDueAtUtc")
    @Mapping(target = "detectedAt", source = "detectedAtUtc")
    @Mapping(target = "endedAt", source = "endedAtUtc")
    @Mapping(target = "nextFollowupAt", source = "nextFollowupAtUtc")
    @Mapping(target = "escalatedAt", source = "escalatedAtUtc")
    FulfillmentExceptionHistoryVO.Delay delay(FulfillmentExceptionService.DelayRow row);

    @Mapping(target = "nextFollowupAt", source = "nextFollowupAtUtc")
    FulfillmentExceptionHistoryVO.Issue issue(FulfillmentExceptionService.IssueRow row);

    @Mapping(target = "nextFollowupAt", source = "nextFollowupAtUtc")
    @Mapping(target = "createdAt", source = "createdAtUtc")
    FulfillmentExceptionHistoryVO.Followup followup(FulfillmentExceptionService.FollowupRow row);

    @Mapping(target = "createdAt", source = "createdAtUtc")
    @Mapping(target = "persistedAt", source = "persistedAtUtc")
    FulfillmentExceptionHistoryVO.Notice notice(FulfillmentNoticeDispatcher.NoticeRow row);

    @Mapping(target = "originalDueAt", source = "originalDueAtUtc")
    @Mapping(target = "nextFollowupAt", source = "nextFollowupAtUtc")
    FulfillmentExceptionQueueVO.Item item(FulfillmentExceptionQueryService.QueueRow row);

    default OffsetDateTime utc(LocalDateTime value) {
        return value == null ? null : value.atOffset(ZoneOffset.UTC);
    }
}
