package com.foodorder.aichat.assistant.tool.copilot;

import com.foodorder.aichat.assistant.tool.*;
import com.foodorder.aichat.client.AfterSaleWorkbenchClient;
import com.foodorder.common.exception.BusinessException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

@Component
@ConditionalOnProperty(prefix="ai.assistant",name="after-sale-read-tools-enabled",havingValue="true")
public class GetAfterSaleQueueTool implements AssistantTool<AfterSaleQueueRequest> {
    private final AfterSaleWorkbenchClient client;
    public GetAfterSaleQueueTool(AfterSaleWorkbenchClient client) { this.client=client; }
    @Override public String name() { return "get_after_sale_queue"; }
    @Override public String description() { return "查询独立售后工作台的申请、平台处理、退款执行及资源恢复队列。统计来自订单服务；只读，不认领、不裁决、不催办。旧整单退款另用退款队列。"; }
    @Override public Class<AfterSaleQueueRequest> inputType() { return AfterSaleQueueRequest.class; }
    @Override public Set<String> allowedRoles() { return Set.of("ADMIN","MERCHANT"); }
    @Override public ActionResult execute(AfterSaleQueueRequest request,AssistantRequestContext context) {
        if(!allowedRoles().contains(context.role())) throw new BusinessException(403,"无权查询售后队列");
        var input=request==null?new AfterSaleQueueRequest(null,"ALL",10):request;
        int limit=input.limit()==null?10:input.limit();String phase=input.phase()==null?"ALL":input.phase();
        if(limit<1 || limit>10 || !Set.of("ALL","MERCHANT","PLATFORM","EXECUTION","RECOVERY","CLOSED").contains(phase)) throw new BusinessException(400,"售后查询参数不合法");
        String scope="ADMIN".equals(context.role())?"admin":"merchant";
        var data=CopilotToolSupport.requireData(()->client.query(scope,context.userId(),context.role(),input.merchantId(),phase,1L,(long)limit));
        if(data.counts()==null || data.queriedAt()==null || data.records()==null || !"order_after_sale".equals(data.source())) throw new BusinessException(503,"售后查询事实未确认");
        var metrics=List.of("MERCHANT","PLATFORM","EXECUTION","RECOVERY","CLOSED").stream().map(key->{
            Long count=data.counts().get(key);if(count==null || count<0) throw new BusinessException(503,"售后统计未确认");
            return new CopilotInsightResult.Metric(label(key),String.valueOf(count),count>0?"warning":"info");
        }).toList();
        var items=data.records().stream().limit(limit).map(item->new CopilotInsightResult.Item(String.valueOf(item.id()),item.afterSaleNo(),
                "单笔退款 ¥"+item.userRefund()+" · "+label(item.phase()),item.overdue()?"逾期":item.status(),"/"+scope+"/orders/"+item.orderId()+"?afterSaleId="+item.id())).toList();
        var result=new CopilotInsightResult(name(),"独立售后队列",data.queriedAt().atZoneSameInstant(ZoneId.of("Asia/Shanghai")).toLocalDateTime(),
                List.of(data.source(),"同一次工作台读取视图"),metrics,items,List.of(),new CopilotInsightResult.Navigation("打开售后工作台","/"+scope+"/after-sales"),"认领、裁决及恢复请在订单详情按权限处理。");
        return ActionResult.success(name(),result,List.of());
    }
    private static String label(String phase) { return switch(phase) { case "MERCHANT"->"待商家审核";case "PLATFORM"->"待平台处理";case "EXECUTION"->"退款处理中";case "RECOVERY"->"效果待恢复";default->"已结束"; }; }
}
