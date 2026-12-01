package com.foodorder.order.service.impl;

import com.foodorder.order.entity.Order;
import com.foodorder.order.entity.OrderFulfillment;
import com.foodorder.order.entity.OrderFulfillmentAction;
import com.foodorder.order.vo.FulfillmentActionVO;
import com.foodorder.order.vo.FulfillmentSummaryVO;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

@Mapper(unmappedTargetPolicy = ReportingPolicy.IGNORE)
interface OrderFulfillmentVoMapper {
    OrderFulfillmentVoMapper INSTANCE = Mappers.getMapper(OrderFulfillmentVoMapper.class);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(source = "fulfillmentVersion", target = "fulfillmentVersion")
    @Mapping(source = "rowVersion", target = "fulfillmentRowVersion")
    @Mapping(source = "preparationStatus", target = "preparationStatus")
    @Mapping(source = "deliveryStatus", target = "deliveryStatus")
    @Mapping(source = "estimatedReadyTime", target = "estimatedReadyTime")
    @Mapping(source = "preparationStartedTime", target = "preparationStartedTime")
    @Mapping(source = "dispatchedTime", target = "dispatchedTime")
    @Mapping(source = "deliveredTime", target = "deliveredTime")
    @Mapping(source = "pickedUpTime", target = "pickedUpTime")
    @Mapping(source = "openIssueCount", target = "openIssueCount")
    void attach(OrderFulfillment state, @MappingTarget Order order);

    FulfillmentSummaryVO summary(Order order);

    FulfillmentActionVO action(OrderFulfillmentAction action);

    com.foodorder.order.vo.FulfillmentIssueVO issue(
            com.foodorder.order.entity.OrderFulfillmentIssue issue);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "fulfillmentVersion", source = "fulfillmentVersion")
    @Mapping(target = "fulfillmentRowVersion", source = "fulfillmentRowVersion")
    @Mapping(target = "preparationStatus", source = "preparationStatus")
    @Mapping(target = "deliveryStatus", source = "deliveryStatus")
    @Mapping(target = "estimatedReadyTime", source = "estimatedReadyTime")
    @Mapping(target = "preparationStartedTime", source = "preparationStartedTime")
    @Mapping(target = "dispatchedTime", source = "dispatchedTime")
    @Mapping(target = "deliveredTime", source = "deliveredTime")
    @Mapping(target = "pickedUpTime", source = "pickedUpTime")
    @Mapping(target = "openIssueCount", source = "openIssueCount")
    void attachLifecycle(Order order, @MappingTarget com.foodorder.order.vo.OrderLifecycleVO vo);
}
