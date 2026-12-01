package com.foodorder.order.vo;

import java.util.List;

public record FulfillmentHistoryVO(
        List<FulfillmentActionVO> actions,
        List<FulfillmentIssueVO> issues,
        FulfillmentPromiseVO promise,
        List<FulfillmentEstimateChangeVO> estimateChanges,
        FulfillmentExceptionHistoryVO exceptions,
        PickupCaseVO pickup,
        FulfillmentResolutionVO resolution) {
    public FulfillmentHistoryVO(
            List<FulfillmentActionVO> actions,
            List<FulfillmentIssueVO> issues,
            FulfillmentPromiseVO promise,
            List<FulfillmentEstimateChangeVO> estimateChanges,
            FulfillmentExceptionHistoryVO exceptions,
            PickupCaseVO pickup) {
        this(actions, issues, promise, estimateChanges, exceptions, pickup, null);
    }

    public FulfillmentHistoryVO(
            List<FulfillmentActionVO> actions,
            List<FulfillmentIssueVO> issues,
            FulfillmentPromiseVO promise,
            List<FulfillmentEstimateChangeVO> estimateChanges,
            FulfillmentExceptionHistoryVO exceptions) {
        this(actions, issues, promise, estimateChanges, exceptions, null);
    }

    public FulfillmentHistoryVO(
            List<FulfillmentActionVO> actions,
            List<FulfillmentIssueVO> issues,
            FulfillmentPromiseVO promise,
            List<FulfillmentEstimateChangeVO> estimateChanges) {
        this(actions, issues, promise, estimateChanges, null);
    }

    public FulfillmentHistoryVO(
            List<FulfillmentActionVO> actions, List<FulfillmentIssueVO> issues) {
        this(actions, issues, null, List.of(), null);
    }
}
