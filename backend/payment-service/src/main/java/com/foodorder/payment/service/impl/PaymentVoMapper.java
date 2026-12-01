package com.foodorder.payment.service.impl;

import com.foodorder.payment.entity.PaymentOrder;
import com.foodorder.payment.entity.PaymentRefund;
import com.foodorder.payment.vo.PaymentPayVO;
import com.foodorder.payment.vo.PaymentRefundVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

/**
 * 支付单/退款单实体 → VO 的纯同名字段映射，实现由 MapStruct 编译期生成。
 * amount 的 null→0 兜底沿用原手写行为（defaultValue="0"）。
 */
@Mapper(unmappedTargetPolicy = ReportingPolicy.IGNORE)
interface PaymentVoMapper {
    com.foodorder.payment.vo.RefundProtocolVO protocol(com.foodorder.payment.entity.PaymentRefundProtocol protocol);

    PaymentVoMapper INSTANCE = Mappers.getMapper(PaymentVoMapper.class);

    @Mapping(target = "amount", source = "amount", defaultValue = "0")
    PaymentPayVO toPayVO(PaymentOrder paymentOrder);

    @Mapping(target = "amount", source = "amount", defaultValue = "0")
    PaymentRefundVO toRefundVO(PaymentRefund refund);

    com.foodorder.payment.vo.PaymentRefundSourceVO toRefundSourceVO(PaymentOrder paymentOrder);
}
