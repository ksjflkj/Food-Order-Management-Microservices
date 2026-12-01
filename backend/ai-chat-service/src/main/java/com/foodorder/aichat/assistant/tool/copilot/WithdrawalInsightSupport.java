package com.foodorder.aichat.assistant.tool.copilot;

import com.foodorder.aichat.client.dto.WithdrawalOverviewDTO;
import java.util.ArrayList;
import java.util.List;

final class WithdrawalInsightSupport {
    private WithdrawalInsightSupport() {}
    static List<CopilotInsightResult.Metric> append(List<CopilotInsightResult.Metric> base,WithdrawalOverviewDTO overview) {
        var result=new ArrayList<>(base);
        if (overview==null || overview.queues()==null) {
            result.add(new CopilotInsightResult.Metric("付款阶段统计","暂不可用","warning"));
            return List.copyOf(result);
        }
        var keys=List.of("READY","PROCESSING","UNKNOWN","PENDING_EVIDENCE","OPEN_EXCEPTION","SUCCEEDED","FAILED","CANCELLED","HISTORY_UNVERIFIED","HISTORY_PAID");
        var labels=List.of("待办理出款","办理中","付款结果待核实","证据待复核","未解决付款异常","已确认打款","确定失败","未出款终止","历史付款待核实","历史付款已核实");
        for(int i=0;i<keys.size();i++) {
            var bucket=overview.queues().get(keys.get(i));
            result.add(new CopilotInsightResult.Metric(labels.get(i),bucket==null?"暂不可用":
                    bucket.count()+" 笔 · "+CopilotToolSupport.money(bucket.amount()),"info"));
        }
        result.add(new CopilotInsightResult.Metric("逐单归属提现占用",CopilotToolSupport.money(overview.attributedHoldAmount()),"info"));
        result.add(new CopilotInsightResult.Metric("付款统计查询时间",String.valueOf(overview.queriedAt()),"info"));
        return List.copyOf(result);
    }
    static final String BOUNDARY="审核通过不代表到账；待审核仅为审核队列，全部在途资金保持提现冻结。证据、异常与付款阶段队列可能重叠，不能相加。累计已提现记账含旧版审核记账，历史已付款核账另列。助手只读，不会申请、审批、办理或复核付款。";
}
