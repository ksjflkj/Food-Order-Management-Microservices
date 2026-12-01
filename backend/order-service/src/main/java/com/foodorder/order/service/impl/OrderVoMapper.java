package com.foodorder.order.service.impl;

import com.foodorder.order.entity.Order;
import com.foodorder.order.entity.OrderItem;
import com.foodorder.order.vo.AdminOrderDetailVO;
import com.foodorder.order.vo.AdminOrderVO;
import com.foodorder.order.vo.MerchantOrderDetailVO;
import com.foodorder.order.vo.MerchantOrderVO;
import com.foodorder.order.vo.OrderDetailVO;
import com.foodorder.order.vo.OrderItemVO;
import com.foodorder.order.vo.OrderListVO;
import com.foodorder.order.vo.OrderPaymentSnapshotVO;
import com.foodorder.order.vo.OrderCreateVO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;
import org.mapstruct.factory.Mappers;

/**
 * Order/OrderItem → VO 的纯同名字段映射，实现类由 MapStruct 在编译期生成。
 *
 * <p>unmappedTargetPolicy=IGNORE 的原因：列表/详情 VO 均继承 {@link com.foodorder.order.vo.OrderLifecycleVO}，
 * 其 can* 布尔位、refundMode、afterSalesDeadline 等由 {@code OrderQueryAssembler#applyLifecycle}
 * 在映射后统一计算；username/shopName/items 也由装配器回查填充。若为此启用
 * 未映射告警，每个方法都要罗列十余个 ignore，得不偿失。
 *
 * <p>代价：本类不提供"新增 VO 字段忘记映射"的编译期提醒，新增 VO 字段时需人工
 * 确认是否要在此补充映射（有 OrderQueryAssembler 相关单测兜底）。
 */
@Mapper(unmappedTargetPolicy = ReportingPolicy.IGNORE)
interface OrderVoMapper {

    OrderVoMapper INSTANCE = Mappers.getMapper(OrderVoMapper.class);

    /** id→orderId、totalAmount→amount 为改名字段，必须显式声明，否则静默留空。 */
    @Mapping(source = "id", target = "orderId")
    @Mapping(source = "totalAmount", target = "amount")
    OrderPaymentSnapshotVO toPaymentSnapshot(Order order);

    @Mapping(source = "id", target = "orderId")
    OrderCreateVO toCreateVO(Order order);

    OrderListVO toListVO(Order order);

    OrderDetailVO toDetailVO(Order order);

    AdminOrderVO toAdminOrderVO(Order order);

    AdminOrderDetailVO toAdminOrderDetailVO(Order order);

    MerchantOrderVO toMerchantOrderVO(Order order);

    MerchantOrderDetailVO toMerchantOrderDetailVO(Order order);

    OrderItemVO toItemVO(OrderItem item);
}
