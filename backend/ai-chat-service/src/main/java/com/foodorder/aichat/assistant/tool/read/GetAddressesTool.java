package com.foodorder.aichat.assistant.tool.read;

import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.AddressAssistantClient;
import com.foodorder.aichat.client.dto.AssistantAddressDTO;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

@Component
public class GetAddressesTool implements AssistantTool<NoArgumentsRequest> {
    private final AddressAssistantClient client;

    public GetAddressesTool(AddressAssistantClient client) {
        this.client = client;
    }

    @Override
    public String name() {
        return "get_addresses";
    }

    @Override
    public String description() {
        return "读取当前用户本人的收货地址摘要和默认标记；联系人、手机号、门牌信息均已脱敏";
    }

    @Override
    public Class<NoArgumentsRequest> inputType() {
        return NoArgumentsRequest.class;
    }

    @Override
    public Set<String> allowedRoles() {
        return AssistantRoles.USER_ROLE;
    }

    @Override
    public ActionResult execute(NoArgumentsRequest request, AssistantRequestContext context) {
        List<AssistantAddressDTO> data = ReadToolSupport.dataOrNull(() -> client.addresses(context.userId()));
        List<AssistantAddressDTO> addresses = data == null ? List.of() : data.stream().limit(10).toList();
        return ActionResult.success(name(), addresses, List.of());
    }
}
