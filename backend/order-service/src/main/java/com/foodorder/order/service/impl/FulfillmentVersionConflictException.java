package com.foodorder.order.service.impl;

import com.foodorder.common.exception.BusinessException;

/** 即使调用入口允许其他业务异常提交，也必须回滚旧履约版本对应的主订单修改。 */
final class FulfillmentVersionConflictException extends BusinessException {
    FulfillmentVersionConflictException() { super(409, "订单履约状态已变化，请刷新后重试"); }
}
