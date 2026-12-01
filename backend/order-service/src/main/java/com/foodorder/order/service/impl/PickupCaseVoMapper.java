package com.foodorder.order.service.impl;

import com.foodorder.order.vo.PickupCaseVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Mapper(unmappedTargetPolicy = ReportingPolicy.ERROR)
interface PickupCaseVoMapper {
    PickupCaseVoMapper INSTANCE = Mappers.getMapper(PickupCaseVoMapper.class);

    @Mapping(target = "readyAt", source = "readyAtUtc")
    @Mapping(target = "originalDeadline", source = "originalDeadlineUtc")
    @Mapping(target = "effectiveDeadline", source = "effectiveDeadlineUtc")
    @Mapping(target = "nextReminderAt", source = "nextReminderAtUtc")
    @Mapping(target = "closedAt", source = "closedAtUtc")
    @Mapping(target = "manualAt", source = "manualAtUtc")
    PickupCaseVO.Case detail(PickupCaseService.CaseRow row);

    PickupCaseVO.Rule rule(PickupCaseService.PolicyRow row);

    @Mapping(target = "contactedAt", source = "contactedAtUtc")
    @Mapping(target = "verifiedAt", source = "verifiedAtUtc")
    @Mapping(target = "createdAt", source = "createdAtUtc")
    PickupCaseVO.Contact contact(PickupCaseService.ContactRow row);

    @Mapping(target = "proposedDeadline", source = "proposedDeadlineUtc")
    @Mapping(target = "expiresAt", source = "expiresAtUtc")
    @Mapping(target = "createdAt", source = "createdAtUtc")
    @Mapping(target = "decidedAt", source = "decidedAtUtc")
    PickupCaseVO.Proposal proposal(PickupCaseService.ProposalRow row);

    @Mapping(target = "inspectedAt", source = "inspectedAtUtc")
    @Mapping(target = "previousDeadline", source = "previousDeadlineUtc")
    @Mapping(target = "newDeadline", source = "newDeadlineUtc")
    @Mapping(target = "createdAt", source = "createdAtUtc")
    PickupCaseVO.Event event(PickupCaseService.EventRow row);

    default OffsetDateTime utc(LocalDateTime value) {
        return value == null ? null : value.atOffset(ZoneOffset.UTC);
    }
}
