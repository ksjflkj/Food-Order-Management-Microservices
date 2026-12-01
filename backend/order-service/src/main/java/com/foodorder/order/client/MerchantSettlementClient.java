package com.foodorder.order.client;

import com.foodorder.common.result.Result;
import com.foodorder.order.client.dto.MerchantSettlementOrderDTO;
import com.foodorder.order.client.dto.*;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(name = "merchant-service", contextId = "orderMerchantSettlementClient")
public interface MerchantSettlementClient {
    @PostMapping("/internal/merchant/settlement/v2/baseline")
    Result<String> baseline(@RequestBody MerchantSettlementBaselineDTO dto);

    @PostMapping("/internal/merchant/settlement/v2/freeze")
    Result<MerchantSettlementHoldResultDTO> freeze(@RequestBody MerchantSettlementHoldDTO dto);

    @PostMapping("/internal/merchant/settlement/v2/release")
    Result<MerchantSettlementHoldResultDTO> release(@RequestBody MerchantSettlementHoldDTO dto);

    @PostMapping("/internal/merchant/settlement/v2/adjust")
    Result<MerchantSettlementAdjustmentResultDTO> adjust(@RequestBody MerchantSettlementAdjustmentDTO dto);

    @PostMapping("/internal/merchant/settlement/order")
    Result<String> settleOrder(@RequestBody MerchantSettlementOrderDTO dto);

    @PostMapping("/internal/merchant/settlement/order/refund")
    Result<String> reverseOrder(@RequestBody MerchantSettlementOrderDTO dto);
}
