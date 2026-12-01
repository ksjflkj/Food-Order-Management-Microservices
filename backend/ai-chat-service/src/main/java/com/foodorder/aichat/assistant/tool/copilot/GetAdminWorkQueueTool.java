package com.foodorder.aichat.assistant.tool.copilot;

import com.foodorder.aichat.assistant.AssistantRemoteFanout;
import com.foodorder.aichat.assistant.tool.ActionResult;
import com.foodorder.aichat.assistant.tool.AssistantRequestContext;
import com.foodorder.aichat.assistant.tool.AssistantRoles;
import com.foodorder.aichat.assistant.tool.AssistantTool;
import com.foodorder.aichat.client.AdminMerchantAssistantClient;
import com.foodorder.aichat.client.AdminNotificationAssistantClient;
import com.foodorder.aichat.client.AdminReviewAssistantClient;
import com.foodorder.aichat.client.AdminSeckillAssistantClient;
import com.foodorder.aichat.client.dto.AdminAssistantMerchantReviewQueueDTO;
import com.foodorder.aichat.client.dto.AdminAssistantReviewModerationQueueDTO;
import com.foodorder.aichat.client.dto.AdminAssistantSeckillReviewQueueDTO;
import com.foodorder.aichat.client.dto.AdminAssistantUnreadSummaryDTO;
import com.foodorder.aichat.client.dto.AdminAssistantWithdrawQueueDTO;
import com.foodorder.common.exception.BusinessException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

@Component
@ConditionalOnProperty(prefix = "ai.assistant", name = "admin-read-tools-enabled", havingValue = "true", matchIfMissing = true)
public class GetAdminWorkQueueTool implements AssistantTool<AdminWorkQueueRequest> {
    private final AdminMerchantAssistantClient merchantClient;
    private final AdminReviewAssistantClient reviewClient;
    private final AdminSeckillAssistantClient seckillClient;
    private final AdminNotificationAssistantClient notificationClient;
    private final AssistantRemoteFanout remoteFanout;

    public GetAdminWorkQueueTool(
            AdminMerchantAssistantClient merchantClient,
            AdminReviewAssistantClient reviewClient,
            AdminSeckillAssistantClient seckillClient,
            AdminNotificationAssistantClient notificationClient
    ) {
        this(merchantClient, reviewClient, seckillClient, notificationClient, new AssistantRemoteFanout(Runnable::run));
    }

    public GetAdminWorkQueueTool(
            AdminMerchantAssistantClient merchantClient,
            AdminReviewAssistantClient reviewClient,
            AdminSeckillAssistantClient seckillClient,
            AdminNotificationAssistantClient notificationClient,
            Executor remoteExecutor
    ) {
        this(merchantClient, reviewClient, seckillClient, notificationClient, new AssistantRemoteFanout(remoteExecutor));
    }

    @Autowired
    public GetAdminWorkQueueTool(
            AdminMerchantAssistantClient merchantClient,
            AdminReviewAssistantClient reviewClient,
            AdminSeckillAssistantClient seckillClient,
            AdminNotificationAssistantClient notificationClient,
            AssistantRemoteFanout remoteFanout
    ) {
        this.merchantClient = merchantClient;
        this.reviewClient = reviewClient;
        this.seckillClient = seckillClient;
        this.notificationClient = notificationClient;
        this.remoteFanout = remoteFanout;
    }

    @Override public String name() { return "get_admin_work_queue"; }
    @Override public String description() {
        return "并行汇总商家审核、提现、评价治理、秒杀审核和管理员未读通知；只读，单模块失败时返回其余结果";
    }
    @Override public Class<AdminWorkQueueRequest> inputType() { return AdminWorkQueueRequest.class; }
    @Override public Set<String> allowedRoles() { return AssistantRoles.ADMIN_ROLE; }

    @Override
    public ActionResult execute(AdminWorkQueueRequest request, AssistantRequestContext context) {
        AdminWorkQueueRequest input = request == null ? new AdminWorkQueueRequest() : request;
        AdminWorkQueueRequest.Focus focus = input.getFocus() == null
                ? AdminWorkQueueRequest.Focus.ALL : input.getFocus();
        int limit = input.getLimit() == null ? 5 : input.getLimit();
        EnumSet<Module> modules = modules(focus);
        List<ModuleRequest> requests = new ArrayList<>();
        if (modules.contains(Module.MERCHANT_REVIEW)) {
            requests.add(new ModuleRequest(Module.MERCHANT_REVIEW, () -> CopilotToolSupport.requireData(
                    () -> merchantClient.merchantReviewQueue(context.userId(), context.role(), limit))));
        }
        if (modules.contains(Module.WITHDRAW)) {
            requests.add(new ModuleRequest(Module.WITHDRAW, () -> CopilotToolSupport.requireData(
                    () -> merchantClient.withdrawQueue(context.userId(), context.role(), limit))));
        }
        if (modules.contains(Module.REVIEW)) {
            requests.add(new ModuleRequest(Module.REVIEW, () -> CopilotToolSupport.requireData(
                    () -> reviewClient.moderationQueue(context.userId(), context.role(), limit))));
        }
        if (modules.contains(Module.SECKILL)) {
            requests.add(new ModuleRequest(Module.SECKILL, () -> CopilotToolSupport.requireData(
                    () -> seckillClient.reviewQueue(context.userId(), context.role(), limit))));
        }
        if (modules.contains(Module.NOTIFICATION)) {
            requests.add(new ModuleRequest(Module.NOTIFICATION, () -> CopilotToolSupport.requireData(
                    () -> notificationClient.unreadSummary(context.userId(), context.role(), limit))));
        }
        try (AssistantRemoteFanout.Scope scope = remoteFanout.openScope()) {
            List<ModuleTask> tasks = new ArrayList<>();
            for (ModuleRequest requestItem : requests) {
                try {
                    tasks.add(new ModuleTask(
                            requestItem.module(), scope.submit(() -> runModule(requestItem)), null
                    ));
                } catch (RejectedExecutionException | TimeoutException rejected) {
                    tasks.add(new ModuleTask(requestItem.module(), null,
                            failure(requestItem.module(), rejected)));
                }
            }
            try {
                scope.awaitAllSettled();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new BusinessException(503, "管理待办查询暂时不可用");
            } catch (TimeoutException timeout) {
                scope.cancelUnfinished();
            }
            List<ModuleResult> results = tasks.stream()
                    .map(task -> completedResult(scope, task))
                    .toList();
            BusinessException authorizationFailure = results.stream()
                    .map(ModuleResult::error)
                    .map(this::businessException)
                    .filter(error -> error != null && (error.getCode() == 401 || error.getCode() == 403))
                    .findFirst()
                    .orElse(null);
            if (authorizationFailure != null) {
                throw new BusinessException(authorizationFailure.getCode(), "当前账号无权查看管理待办");
            }
            List<ModuleResult> successes = results.stream().filter(result -> result.error() == null).toList();
            if (successes.isEmpty()) {
                throw new BusinessException(503, "管理待办查询暂时不可用");
            }

            List<String> sources = new ArrayList<>();
            List<CopilotInsightResult.Metric> metrics = new ArrayList<>();
            List<CopilotInsightResult.Item> items = new ArrayList<>();
            for (ModuleResult result : successes) {
                append(result, sources, metrics, items);
            }
            List<AdminWorkQueueResult.PartialFailure> failures = results.stream()
                    .filter(result -> result.error() != null)
                    .map(result -> new AdminWorkQueueResult.PartialFailure(
                            result.module().name(), result.module().label, "该模块暂时不可用，已保留其他待办结果"
                    ))
                    .toList();
            String boundary = failures.isEmpty()
                    ? "仅展示所选范围内每类最多 " + limit + " 条只读样本；不会审核、审批、屏蔽、退款或修改活动。"
                    : "已返回可用模块；有 " + failures.size() + " 个模块暂不可用。每类最多 " + limit
                    + " 条，只读且不会执行任何管理动作。";
            AdminWorkQueueResult data = new AdminWorkQueueResult(
                    name(), "平台管理待办", LocalDateTime.now(), sources, metrics, items, List.of(),
                    new CopilotInsightResult.Navigation("打开管理首页", "/admin/home"), boundary+WithdrawalInsightSupport.BOUNDARY, failures
            );
            return ActionResult.success(name(), data, List.of());
        }
    }

    private void append(
            ModuleResult result,
            List<String> sources,
            List<CopilotInsightResult.Metric> metrics,
            List<CopilotInsightResult.Item> items
    ) {
        switch (result.module()) {
            case MERCHANT_REVIEW -> appendMerchantReview(
                    (AdminAssistantMerchantReviewQueueDTO) result.data(), sources, metrics, items);
            case WITHDRAW -> appendWithdraw(
                    (AdminAssistantWithdrawQueueDTO) result.data(), sources, metrics, items);
            case REVIEW -> appendReview(
                    (AdminAssistantReviewModerationQueueDTO) result.data(), sources, metrics, items);
            case SECKILL -> appendSeckill(
                    (AdminAssistantSeckillReviewQueueDTO) result.data(), sources, metrics, items);
            case NOTIFICATION -> appendNotification(
                    (AdminAssistantUnreadSummaryDTO) result.data(), sources, metrics, items);
        }
    }

    private void appendMerchantReview(AdminAssistantMerchantReviewQueueDTO data, List<String> sources,
                                      List<CopilotInsightResult.Metric> metrics,
                                      List<CopilotInsightResult.Item> items) {
        sources.add("商家待审核队列");
        metrics.add(metric("商家待审核", data.total(), data.total() == 0 ? "success" : "warning"));
        data.items().stream().filter(item -> item != null && item.merchantId() != null).forEach(item -> items.add(
                new CopilotInsightResult.Item("merchant-" + item.merchantId(),
                        CopilotToolSupport.safeText(item.shopName()),
                        "入驻申请 · " + CopilotToolSupport.time(item.createdAt()), "商家待审核", "/admin/merchant")
        ));
    }

    private void appendWithdraw(AdminAssistantWithdrawQueueDTO data, List<String> sources,
                                List<CopilotInsightResult.Metric> metrics,
                                List<CopilotInsightResult.Item> items) {
        sources.add("提现审核及付款阶段只读统计");
        metrics.add(metric("提现待审核", data.total(), data.total() == 0 ? "success" : "warning"));
        metrics.addAll(WithdrawalInsightSupport.append(List.of(),data.withdrawalOverview()));
        data.items().stream().filter(item -> item != null && item.withdrawId() != null).forEach(item -> items.add(
                new CopilotInsightResult.Item("withdraw-" + item.withdrawId(),
                        CopilotToolSupport.safeText(item.merchantName()),
                        "提现 " + CopilotToolSupport.money(item.amount()) + " · "
                                + CopilotToolSupport.time(item.createdAt()),
                        "提现待审核", "/admin/settlement")
        ));
    }

    private void appendReview(AdminAssistantReviewModerationQueueDTO data, List<String> sources,
                              List<CopilotInsightResult.Metric> metrics,
                              List<CopilotInsightResult.Item> items) {
        sources.add("近30天评价治理队列");
        metrics.add(metric("低分评价", data.lowRatingCount(), data.lowRatingCount() == 0 ? "success" : "warning"));
        metrics.add(metric("待回复评价", data.pendingReplyCount(), data.pendingReplyCount() == 0 ? "success" : "warning"));
        data.items().stream().filter(item -> item != null && item.reviewId() != null).forEach(item -> items.add(
                new CopilotInsightResult.Item("review-" + item.reviewId(),
                        (item.rating() == null ? "未评分" : item.rating() + " 星评价"),
                        CopilotToolSupport.safeText(item.content()) + " · "
                                + CopilotToolSupport.time(item.createTime()),
                        "评价待治理", "/admin/reviews")
        ));
    }

    private void appendSeckill(AdminAssistantSeckillReviewQueueDTO data, List<String> sources,
                               List<CopilotInsightResult.Metric> metrics,
                               List<CopilotInsightResult.Item> items) {
        sources.add("秒杀审核与运行告警");
        metrics.add(metric("秒杀待审核", data.pendingReviewCount(),
                data.pendingReviewCount() == 0 ? "success" : "warning"));
        metrics.add(metric("秒杀运行告警", data.operationalAlertCount(),
                data.operationalAlertCount() == 0 ? "success" : "danger"));
        data.items().stream().filter(item -> item != null && item.activityId() != null).forEach(item -> items.add(
                new CopilotInsightResult.Item("seckill-" + item.activityId(),
                        CopilotToolSupport.safeText(item.title()),
                        CopilotToolSupport.safeText(item.attentionSummary()) + " · "
                                + CopilotToolSupport.time(item.startTime()),
                        "秒杀待办", "/admin/seckill-review")
        ));
    }

    private void appendNotification(AdminAssistantUnreadSummaryDTO data, List<String> sources,
                                    List<CopilotInsightResult.Metric> metrics,
                                    List<CopilotInsightResult.Item> items) {
        sources.add("管理员未读通知");
        metrics.add(metric("未读管理通知", data.unreadTotal(), data.unreadTotal() == 0 ? "success" : "info"));
        data.items().stream().filter(item -> item != null && item.notificationId() != null).forEach(item -> items.add(
                new CopilotInsightResult.Item("notification-" + item.notificationId(),
                        CopilotToolSupport.safeText(item.title()),
                        CopilotToolSupport.safeText(item.category()) + " · "
                                + CopilotToolSupport.time(item.createTime()),
                        "未读通知", notificationPath(item))
        ));
    }

    private String notificationPath(AdminAssistantUnreadSummaryDTO.Item item) {
        String category = item.category() == null ? "" : item.category().toUpperCase();
        String bizType = item.bizType() == null ? "" : item.bizType().toUpperCase();
        if ("MERCHANT_AUDIT".equals(category) || "MERCHANT".equals(bizType)) return "/admin/merchant";
        if ("WITHDRAW".equals(category) || "WITHDRAW".equals(bizType)) return "/admin/settlement";
        if ("SECKILL".equals(category) || "SECKILL".equals(bizType)) return "/admin/seckill-review";
        if ("REVIEW".equals(category) || "REVIEW".equals(bizType)) return "/admin/reviews";
        if ("POINTS".equals(category) || "POINTS".equals(bizType)) return "/admin/points";
        if (("ORDER".equals(bizType) || Set.of("ORDER", "REFUND", "ARBITRATION").contains(category))
                && item.bizId() != null && item.bizId() > 0) {
            return "/admin/orders/" + item.bizId();
        }
        return "/admin/home";
    }

    private CopilotInsightResult.Metric metric(String label, long value, String tone) {
        return new CopilotInsightResult.Metric(label, String.valueOf(value), tone);
    }

    private EnumSet<Module> modules(AdminWorkQueueRequest.Focus focus) {
        return focus == AdminWorkQueueRequest.Focus.ALL
                ? EnumSet.allOf(Module.class)
                : EnumSet.of(Module.valueOf(focus.name()));
    }

    private ModuleResult runModule(ModuleRequest request) {
        try {
            return new ModuleResult(request.module(), request.request().get(), null);
        } catch (Throwable error) {
            return new ModuleResult(request.module(), null, unwrap(error));
        }
    }

    private RuntimeException unwrap(Throwable error) {
        if (error == null) return null;
        return error instanceof RuntimeException runtime ? runtime : new RuntimeException(error);
    }

    private ModuleResult completedResult(AssistantRemoteFanout.Scope scope, ModuleTask task) {
        if (task.immediateResult() != null) {
            return task.immediateResult();
        }
        if (task.future().isCancelled()) {
            return failure(task.module(), new TimeoutException("assistant remote fanout deadline exceeded"));
        }
        try {
            return scope.completedValue(task.future());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return failure(task.module(), interrupted);
        } catch (ExecutionException failed) {
            return failure(task.module(), failed.getCause());
        }
    }

    private ModuleResult failure(Module module, Throwable error) {
        return new ModuleResult(module, null, unwrap(error));
    }

    private BusinessException businessException(RuntimeException error) {
        if (error == null) return null;
        if (error instanceof BusinessException business) return business;
        return error.getCause() instanceof BusinessException business ? business : null;
    }

    private enum Module {
        MERCHANT_REVIEW("商家审核"),
        WITHDRAW("提现审核"),
        REVIEW("评价治理"),
        SECKILL("秒杀审核"),
        NOTIFICATION("管理通知");

        private final String label;
        Module(String label) { this.label = label; }
    }

    private record ModuleRequest(Module module, Supplier<?> request) {}
    private record ModuleTask(Module module, FutureTask<ModuleResult> future, ModuleResult immediateResult) {}
    private record ModuleResult(Module module, Object data, RuntimeException error) {}
}
