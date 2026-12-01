package com.foodorder.aichat.assistant.tool.refund;

import com.foodorder.aichat.client.dto.AfterSaleApplyCommand;
import com.foodorder.common.constant.RefundReasonCode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;
import org.springframework.ai.tool.annotation.ToolParam;
import java.math.BigDecimal;
import java.util.List;

@Getter
@Setter
public class AfterSalePreviewRequest {
    @NotNull @Positive @ToolParam(description="本人订单ID") private Long orderId;
    @NotNull @Min(0) @ToolParam(description="售后选项返回的原售后账户版本") private Long expectedVersion;
    @NotNull @Min(0) @ToolParam(description="售后选项返回的原履约版本") private Long expectedFulfillmentVersion;
    @NotNull @Size(max=100) @ToolParam(description="用户明确选择的原订单明细ID和数量，禁止擅自选择全单") private List<@Valid Item> items;
    @NotNull @DecimalMin("0") @Digits(integer=8,fraction=2) @ToolParam(description="用户选择的包装费退款，未选择为0") private BigDecimal packagingRefund;
    @NotNull @DecimalMin("0") @Digits(integer=8,fraction=2) @ToolParam(description="用户选择的配送费退款，未选择为0") private BigDecimal deliveryRefund;
    @NotNull @ToolParam(description="用户选择的允许退款原因") private RefundReasonCode reasonCode;
    @Size(max=120) @ToolParam(required=false,description="原因补充说明，不能包含凭证内容") private String reasonDetails;
    public record Item(@NotNull @Positive Long orderItemId,@Min(1) int quantity) {}
    AfterSaleApplyCommand command(String requestNo) {
        return new AfterSaleApplyCommand(requestNo,expectedVersion,expectedFulfillmentVersion,
                items.stream().map(item -> new AfterSaleApplyCommand.ItemQuantity(item.orderItemId(),item.quantity())).toList(),
                packagingRefund,deliveryRefund,reasonCode,reasonDetails,List.of(),null);
    }
}
