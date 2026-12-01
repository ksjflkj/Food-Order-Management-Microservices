package com.foodorder.aichat.client.dto;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;

public record FulfillmentSummaryDTO(String fulfillmentMode, Integer fulfillmentVersion, String preparationStatus,
        String deliveryStatus, LocalDateTime deliveredTime, LocalDateTime pickedUpTime, Integer openIssueCount,
        Promise promise,Pickup pickup,Refund refund,String nextStep) {
    public FulfillmentSummaryDTO(String mode,Integer version,String preparation,String delivery,LocalDateTime delivered,
            LocalDateTime pickedUp,Integer issues) {
        this(mode,version,preparation,delivery,delivered,pickedUp,issues,null,null,null,null);
    }
    public record Promise(boolean enrolled,Integer agreementVersion,String ruleVersion,String sourceZone,String source,
            OffsetDateTime acceptedAt,OffsetDateTime promisedReadyAt,OffsetDateTime promisedDeliveryAt,Long estimateVersion,
            OffsetDateTime estimatedReadyAt,OffsetDateTime estimatedDeliveryAt) { }
    public record Pickup(String stage,OffsetDateTime originalDeadline,OffsetDateTime effectiveDeadline,String foodStatus,boolean hasProposalReference) { }
    public record Refund(Long activeAfterSaleId,boolean resourcesCompleted,boolean fullRemainingRefundCompleted) { }
}
