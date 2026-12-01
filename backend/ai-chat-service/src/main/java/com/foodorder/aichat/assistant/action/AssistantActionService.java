package com.foodorder.aichat.assistant.action;

import com.foodorder.aichat.assistant.audit.AssistantActionAuditRecord;
import com.foodorder.aichat.assistant.audit.AssistantActionAuditRepository;
import com.foodorder.aichat.config.AiProperties;
import com.foodorder.aichat.vo.ActionProposalVO;
import com.foodorder.aichat.vo.AssistantActionVO;
import com.foodorder.common.constant.AssistantBusinessErrorCode;
import com.foodorder.common.exception.BusinessException;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class AssistantActionService {
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final PendingActionStore store;
    private final AssistantActionAuditRepository auditRepository;
    private final ActionPolicy actionPolicy;
    private final AssistantActionExecutor actionExecutor;
    private final AiProperties properties;

    public AssistantActionService(
            PendingActionStore store,
            AssistantActionAuditRepository auditRepository,
            ActionPolicy actionPolicy,
            AssistantActionExecutor actionExecutor,
            AiProperties properties
    ) {
        this.store = store;
        this.auditRepository = auditRepository;
        this.actionPolicy = actionPolicy;
        this.actionExecutor = actionExecutor;
        this.properties = properties;
    }

    public ActionProposalVO createPendingAction(
            Long userId,
            String role,
            AssistantActionType type,
            Map<String, Object> summary
    ) {
        return createOwnedAction(userId, role, type, summary, "act-" + UUID.randomUUID());
    }

    /** Python 意图先由 Java 固定动作号；不允许重试时换 UUID 创建第二份提案。 */
    public ActionProposalVO createPendingAction(Long userId, String role, AssistantActionType type,
                                               Map<String, Object> summary, String actionId) {
        if (actionId == null || !actionId.matches("act-py-[0-9a-f]{40}")) {
            throw new BusinessException(400, "实验动作编号不合法");
        }
        return createOwnedAction(userId, role, type, summary, actionId);
    }

    private ActionProposalVO createOwnedAction(Long userId, String role, AssistantActionType type,
                                              Map<String, Object> summary, String actionId) {
        requireIdentity(userId, role);
        actionPolicy.requireAllowed(role, type);

        long ttlSeconds = properties.getAssistant().getActionTtlSeconds();
        Instant createdAt = Instant.now();
        Instant expiresAt = createdAt.plusSeconds(ttlSeconds);
        String confirmationToken = confirmationToken();
        Map<String, Object> actionSummary = summary == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(summary));
        PendingAction action = new PendingAction(
                actionId,
                userId,
                role,
                type,
                AssistantActionStatus.PENDING_CONFIRMATION,
                sha256(confirmationToken),
                actionSummary,
                createdAt,
                expiresAt
        );
        auditRepository.create(action);
        try {
            store.save(action, ttlSeconds);
        } catch (RuntimeException ex) {
            markPendingStoreFailure(action, ex);
            throw ex;
        }
        return new ActionProposalVO(
                actionId,
                type,
                action.status(),
                actionSummary,
                expiresAt,
                confirmationToken
        );
    }

    public AssistantActionVO getAction(Long userId, String role, String actionId) {
        requireIdentity(userId, role);
        Optional<PendingAction> pending = findPendingAction(actionId);
        if (pending.isPresent()) {
            PendingAction action = pending.orElseThrow();
            requireOwner(action, userId, role);
            Optional<AssistantActionAuditRecord> audited = terminalAudit(actionId);
            if (audited.isPresent()) {
                return toView(audited.orElseThrow());
            }
            return toView(action);
        }
        AssistantActionAuditRecord audited = auditRepository.find(actionId)
                .orElseThrow(() -> new BusinessException(404, "助手动作不存在"));
        requireOwner(audited, userId, role);
        return toView(expireIfNecessary(audited));
    }

    public AssistantActionVO cancelAction(Long userId, String role, String actionId) {
        requireIdentity(userId, role);
        PendingActionTransition transition = store.cancel(actionId, userId, role);
        switch (transition) {
            case NOT_FOUND -> throw new BusinessException(404, "助手动作不存在或已过期");
            case FORBIDDEN -> throw new BusinessException(403, "无权访问该助手动作");
            case CONFLICT -> throw new BusinessException(409, "当前状态无法取消该助手动作");
            case CANCELLED -> {
                boolean audited = auditRepository.transition(
                        actionId, userId, role,
                        AssistantActionStatus.PENDING_CONFIRMATION,
                        AssistantActionStatus.CANCELLED,
                        "CANCELLED_BY_USER", null, Instant.now()
                );
                if (!audited) {
                    throw new BusinessException(503, "助手动作状态同步失败");
                }
                return getAction(userId, role, actionId);
            }
            default -> throw new BusinessException(503, "助手动作状态暂时不可用");
        }
    }

    public AssistantActionVO confirmAction(
            Long userId,
            String role,
            String actionId,
            String confirmationToken,
            String idempotencyKey
    ) {
        requireIdentity(userId, role);
        if (confirmationToken == null || confirmationToken.isBlank()) {
            throw new BusinessException(400, "确认令牌不能为空");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new BusinessException(400, "缺少确认幂等键");
        }
        if (!actionId.equals(idempotencyKey)) {
            throw new BusinessException(400, "确认幂等键与动作不匹配");
        }

        PendingAction beforeClaim = store.find(actionId)
                .orElseThrow(() -> new BusinessException(410, "助手动作不存在或已过期"));
        requireOwner(beforeClaim, userId, role);
        actionPolicy.requireAllowed(role, beforeClaim.type());
        if (!actionPolicy.requiresConfirmation(beforeClaim.type())) {
            throw new BusinessException(409, "该动作不使用确认执行链路");
        }
        if (!beforeClaim.expiresAt().isAfter(Instant.now())) {
            expireAudit(beforeClaim);
            throw new BusinessException(410, "助手动作已过期，请重新生成");
        }

        PendingActionTransition transition = store.claim(
                actionId, userId, role, sha256(confirmationToken)
        );
        return switch (transition) {
            case CLAIMED -> executeClaimed(beforeClaim.withStatus(AssistantActionStatus.EXECUTING));
            case SUCCEEDED -> {
                synchronizeSucceededAudit(beforeClaim.withStatus(AssistantActionStatus.SUCCEEDED));
                yield getAction(userId, role, actionId);
            }
            case INVALID_TOKEN -> throw new BusinessException(403, "确认令牌无效");
            case FORBIDDEN -> throw new BusinessException(403, "无权访问该助手动作");
            case NOT_FOUND -> throw new BusinessException(410, "助手动作不存在或已过期");
            case CONFLICT, UPDATED, CANCELLED -> getAction(userId, role, actionId);
        };
    }

    private void requireIdentity(Long userId, String role) {
        if (userId == null || role == null || role.isBlank()) {
            throw new BusinessException(400, "请先登录后再使用智能助手");
        }
    }

    private void requireOwner(PendingAction action, Long userId, String role) {
        if (!action.userId().equals(userId) || !action.role().equals(role)) {
            throw new BusinessException(403, "无权访问该助手动作");
        }
    }

    private void requireOwner(AssistantActionAuditRecord action, Long userId, String role) {
        if (!action.userId().equals(userId) || !action.role().equals(role)) {
            throw new BusinessException(403, "无权访问该助手动作");
        }
    }

    private AssistantActionVO toView(PendingAction action) {
        return new AssistantActionVO(
                action.actionId(), action.type(), action.status(),
                action.summary(), action.createdAt(), action.expiresAt()
        );
    }

    private AssistantActionVO toView(AssistantActionAuditRecord action) {
        return new AssistantActionVO(
                action.actionId(), action.type(), action.status(),
                action.summary(), action.createdAt(), action.expiresAt()
        );
    }

    private Optional<PendingAction> findPendingAction(String actionId) {
        try {
            return store.find(actionId);
        } catch (BusinessException ex) {
            if (ex.getCode() == 503) {
                return Optional.empty();
            }
            throw ex;
        }
    }

    private AssistantActionVO executeClaimed(PendingAction action) {
        if (!markAuditExecuting(action)) {
            PendingAction retryable = action.withStatusAndSummary(
                    AssistantActionStatus.RETRYABLE,
                    mergeSummary(action.summary(), Map.of(
                            "errorCode", "ACTION_AUDIT_CONFLICT",
                            "errorMessage", "动作状态同步失败，请重试"
                    ))
            );
            store.complete(
                    action.actionId(), action.userId(), action.role(),
                    AssistantActionStatus.RETRYABLE, retryable.summary()
            );
            throw new BusinessException(503, "助手动作状态同步失败");
        }

        try {
            Map<String, Object> result = actionExecutor.execute(action);
            Map<String, Object> completedSummary = mergeSummary(action.summary(), result);
            return completeAction(
                    action, AssistantActionStatus.SUCCEEDED,
                    "ACTION_SUCCEEDED", null, completedSummary
            );
        } catch (BusinessException ex) {
            // 创建仍在进行或结果未知时保留原动作，不能把重试变成新的用户意图。
            AssistantActionStatus status = ex.getCode() >= 500 || ex.getCode() == 408 || ex.getCode() == 425 || ex.getCode() == 429
                    || ex.getOutcome() == com.foodorder.common.result.OutcomeStatus.UNKNOWN
                    ? AssistantActionStatus.RETRYABLE
                    : AssistantActionStatus.FAILED;
            String businessErrorCode = AssistantBusinessErrorCode.fromCode(ex.getCode())
                    .map(Enum::name)
                    .orElse("BUSINESS_" + ex.getCode());
            Map<String, Object> failedSummary = mergeSummary(action.summary(), Map.of(
                    "errorCode", businessErrorCode,
                    "errorMessage", safeErrorMessage(ex)
            ));
            return completeAction(
                    action, status, null, businessErrorCode, failedSummary
            );
        } catch (RuntimeException ex) {
            Map<String, Object> failedSummary = mergeSummary(action.summary(), Map.of(
                    "errorCode", "DOWNSTREAM_UNAVAILABLE",
                    "errorMessage", "业务服务暂时不可用，请稍后重试"
            ));
            return completeAction(
                    action, AssistantActionStatus.RETRYABLE,
                    null, "DOWNSTREAM_UNAVAILABLE", failedSummary
            );
        }
    }

    private AssistantActionVO completeAction(
            PendingAction action,
            AssistantActionStatus targetStatus,
            String resultCode,
            String errorCode,
            Map<String, Object> summary
    ) {
        PendingActionTransition stored = PendingActionTransition.NOT_FOUND;
        RuntimeException storeFailure = null;
        try {
            stored = store.complete(
                    action.actionId(), action.userId(), action.role(), targetStatus, summary
            );
        } catch (RuntimeException ex) {
            storeFailure = ex;
        }
        if (storeFailure == null
                && stored != PendingActionTransition.UPDATED
                && !(targetStatus == AssistantActionStatus.SUCCEEDED
                && stored == PendingActionTransition.SUCCEEDED)
                && stored != PendingActionTransition.NOT_FOUND) {
            throw new BusinessException(503, "助手动作状态同步失败");
        }

        boolean audited = auditRepository.transitionWithSummary(
                action.actionId(), action.userId(), action.role(),
                AssistantActionStatus.EXECUTING, targetStatus,
                resultCode, errorCode, summary, Instant.now()
        );
        if (!audited) {
            throw new BusinessException(503, "助手动作审计同步失败");
        }
        return toView(action.withStatusAndSummary(targetStatus, summary));
    }

    private boolean markAuditExecuting(PendingAction action) {
        Instant now = Instant.now();
        if (auditRepository.transitionWithSummary(
                action.actionId(), action.userId(), action.role(),
                AssistantActionStatus.PENDING_CONFIRMATION,
                AssistantActionStatus.EXECUTING,
                null, null, action.summary(), now
        )) {
            return true;
        }
        return auditRepository.transitionWithSummary(
                action.actionId(), action.userId(), action.role(),
                AssistantActionStatus.RETRYABLE,
                AssistantActionStatus.EXECUTING,
                null, null, action.summary(), now
        );
    }

    private void synchronizeSucceededAudit(PendingAction action) {
        Optional<AssistantActionAuditRecord> current = auditRepository.find(action.actionId());
        if (current.isEmpty() || current.orElseThrow().status() == AssistantActionStatus.SUCCEEDED) {
            return;
        }
        auditRepository.transitionWithSummary(
                action.actionId(), action.userId(), action.role(),
                AssistantActionStatus.EXECUTING,
                AssistantActionStatus.SUCCEEDED,
                "ACTION_SUCCEEDED", null, action.summary(), Instant.now()
        );
    }

    private Optional<AssistantActionAuditRecord> terminalAudit(String actionId) {
        Optional<AssistantActionAuditRecord> audited;
        try {
            audited = auditRepository.find(actionId);
        } catch (BusinessException ex) {
            if (ex.getCode() == 503) {
                return Optional.empty();
            }
            throw ex;
        }
        if (audited.isEmpty()) {
            return Optional.empty();
        }
        AssistantActionStatus status = audited.orElseThrow().status();
        return status == AssistantActionStatus.SUCCEEDED
                || status == AssistantActionStatus.FAILED
                || status == AssistantActionStatus.CANCELLED
                || status == AssistantActionStatus.EXPIRED
                ? audited
                : Optional.empty();
    }

    private Map<String, Object> mergeSummary(
            Map<String, Object> original,
            Map<String, Object> additions
    ) {
        Map<String, Object> merged = new LinkedHashMap<>(original);
        if (additions != null) {
            additions.forEach((key, value) -> {
                if (key != null && value != null) {
                    merged.put(key, value);
                }
            });
        }
        return Collections.unmodifiableMap(merged);
    }

    private String safeErrorMessage(BusinessException ex) {
        return ex.getMessage() == null || ex.getMessage().isBlank()
                ? "业务校验失败，请重新确认"
                : ex.getMessage();
    }

    private void expireAudit(PendingAction action) {
        auditRepository.transition(
                action.actionId(), action.userId(), action.role(),
                AssistantActionStatus.PENDING_CONFIRMATION,
                AssistantActionStatus.EXPIRED,
                null, "ACTION_EXPIRED", Instant.now()
        );
    }

    private AssistantActionAuditRecord expireIfNecessary(AssistantActionAuditRecord action) {
        if (action.status() != AssistantActionStatus.PENDING_CONFIRMATION
                || action.expiresAt() == null
                || action.expiresAt().isAfter(Instant.now())) {
            return action;
        }
        Instant expiredAt = Instant.now();
        boolean expired = auditRepository.transition(
                action.actionId(), action.userId(), action.role(),
                AssistantActionStatus.PENDING_CONFIRMATION,
                AssistantActionStatus.EXPIRED,
                null, "ACTION_EXPIRED", expiredAt
        );
        if (expired) {
            return action.withStatus(AssistantActionStatus.EXPIRED, null, "ACTION_EXPIRED", expiredAt);
        }
        return auditRepository.find(action.actionId()).orElse(action);
    }

    private void markPendingStoreFailure(PendingAction action, RuntimeException storeFailure) {
        try {
            auditRepository.transition(
                    action.actionId(), action.userId(), action.role(),
                    AssistantActionStatus.PENDING_CONFIRMATION,
                    AssistantActionStatus.FAILED,
                    null, "PENDING_STORE_UNAVAILABLE", Instant.now()
            );
        } catch (RuntimeException auditFailure) {
            storeFailure.addSuppressed(auditFailure);
        }
    }

    private String confirmationToken() {
        byte[] token = new byte[32];
        SECURE_RANDOM.nextBytes(token);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(token);
    }

    private String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }
}
