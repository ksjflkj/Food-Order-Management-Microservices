package com.foodorder.aichat.assistant.tool.read;

import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantReference;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.MarketingAssistantClient;
import com.foodorder.aichat.client.dto.AssistantCouponDTO;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

@Component
public class GetCouponsTool implements AssistantTool<CouponQueryRequest> {
    private final MarketingAssistantClient client;

    public GetCouponsTool(MarketingAssistantClient client) {
        this.client = client;
    }

    @Override
    public String name() {
        return "get_coupons";
    }

    @Override
    public String description() {
        return "查询当前用户本人当前可使用的已领取优惠券，最多返回10条；结果已排除已使用、过期、未开始和已禁用优惠券";
    }

    @Override
    public Class<CouponQueryRequest> inputType() {
        return CouponQueryRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.USER_ROLE;
    }

    @Override
    public ActionResult execute(CouponQueryRequest request, AssistantRequestContext context) {
        List<AssistantCouponDTO> data = ReadToolSupport.dataOrNull(
                () -> client.coupons(context.userId(), request.getLimit())
        );
        List<AssistantCouponDTO> coupons = data == null ? List.of() : data.stream().limit(10).toList();
        List<AssistantReference> references = coupons.stream()
                .map(coupon -> new AssistantReference(
                        "COUPON", coupon.id().toString(), coupon.name(),
                        coupon.merchantId() == null ? null : "/app/merchant/" + coupon.merchantId()
                ))
                .toList();
        return ActionResult.success(name(), coupons, references);
    }
}
