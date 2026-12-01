package com.foodorder.order.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.order.client.MerchantInternalClient;
import com.foodorder.order.config.OrderAfterSaleProperties;
import com.foodorder.order.dto.EvidenceUploadCommand;
import com.foodorder.order.entity.Order;
import com.foodorder.order.entity.OrderAfterSaleEvidence;
import com.foodorder.order.mapper.OrderAfterSaleAccountMapper;
import com.foodorder.order.mapper.OrderAfterSaleEvidenceMapper;
import com.foodorder.order.mapper.OrderFulfillmentMapper;
import com.foodorder.order.mapper.OrderMapper;
import com.foodorder.order.vo.EvidencePermitVO;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** 文件服务只操作字节；订单归属、未提交草稿和已绑定售后的读取范围由本服务授权。 */
@Service
public class OrderEvidenceService {
    private final OrderMapper orders;
    private final OrderFulfillmentMapper fulfillment;
    private final OrderAfterSaleAccountMapper accounts;
    private final OrderAfterSaleEvidenceMapper files;
    private final MerchantInternalClient merchants;
    private final OrderAfterSaleProperties properties;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final boolean ready;
    private final boolean uploadEnabled;

    public OrderEvidenceService(
            OrderMapper orders,
            OrderFulfillmentMapper fulfillment,
            OrderAfterSaleAccountMapper accounts,
            OrderAfterSaleEvidenceMapper files,
            MerchantInternalClient merchants,
            OrderAfterSaleProperties properties,
            PlatformTransactionManager manager,
            Clock clock,
            JdbcTemplate jdbc,
            @Value("${foodorder.order.after-sale.evidence-upload-enabled:false}")
                    boolean uploadEnabled) {
        this.orders = orders;
        this.fulfillment = fulfillment;
        this.accounts = accounts;
        this.files = files;
        this.merchants = merchants;
        this.properties = properties;
        this.clock = clock;
        transactions = new TransactionTemplate(manager);
        this.uploadEnabled = uploadEnabled;
        Integer count =
                jdbc.queryForObject(
                        "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='order_after_sale_evidence'",
                        Integer.class);
        ready = count != null && count == 1;
        if (uploadEnabled && !ready)
            throw new IllegalStateException("Private evidence registry migration missing");
    }

    public boolean uploadAvailable() {
        return ready && uploadEnabled;
    }

    public List<com.foodorder.order.vo.EvidenceDraftVO> drafts(Long userId, Long orderId) {
        Order order = orders.selectById(orderId);
        require(order != null && Objects.equals(order.getUserId(), userId), "无权操作原订单");
        if (!ready) return List.of();
        return files
                .selectList(
                        new LambdaQueryWrapper<OrderAfterSaleEvidence>()
                                .eq(OrderAfterSaleEvidence::getOrderId, orderId)
                                .eq(OrderAfterSaleEvidence::getUserId, userId)
                                .isNull(OrderAfterSaleEvidence::getBoundAfterSaleId)
                                .ne(OrderAfterSaleEvidence::getStatus, "RETIRED")
                                .orderByAsc(OrderAfterSaleEvidence::getId)
                                .last("LIMIT 5"))
                .stream()
                .map(EvidenceVoMapper.INSTANCE::draft)
                .toList();
    }

    public EvidencePermitVO reserve(Long userId, EvidenceUploadCommand command) {
        require(ready, "私有凭证权限索引尚未迁移");
        require(
                userId != null
                        && userId > 0
                        && command != null
                        && command.orderId() != null
                        && command.orderId() > 0
                        && command.requestNo() != null
                        && command.requestNo().matches("[A-Za-z0-9_-]{1,64}")
                        && command.contentType() != null
                        && Set.of("image/png", "image/jpeg").contains(command.contentType())
                        && command.byteSize() != null
                        && command.byteSize() > 0
                        && command.byteSize() <= 5242880
                        && command.contentSha256() != null
                        && command.contentSha256().matches("[a-f0-9]{64}"),
                "凭证格式大小或请求号无效");
        String digest = hash(List.of(userId, command));
        return transactions.execute(
                tx -> {
                    Order order = lockOwned(userId, command.orderId());
                    OrderAfterSaleEvidence previous =
                            files.selectOne(
                                    new LambdaQueryWrapper<OrderAfterSaleEvidence>()
                                            .eq(OrderAfterSaleEvidence::getUserId, userId)
                                            .eq(
                                                    OrderAfterSaleEvidence::getRequestNo,
                                                    command.requestNo())
                                            .last("FOR UPDATE"));
                    if (previous != null) {
                        require(previous.getRequestDigest().equals(digest), "上传原请求不能改变文件或订单");
                        require(!"RETIRED".equals(previous.getStatus()), "该上传请求已撤销");
                        return EvidenceVoMapper.INSTANCE.permit(previous);
                    }
                    require(
                            uploadAvailable() && properties.canApply(order.getMerchantId()),
                            "暂未开放私有凭证上传");
                    require(
                            Set.of("PAID", "ACCEPTED", "READY_FOR_RECEIPT", "COMPLETED")
                                    .contains(order.getStatus()),
                            "当前订单不能上传售后凭证");
                    if ("COMPLETED".equals(order.getStatus()))
                        require(
                                order.getCompletedTime() != null
                                        && !order.getCompletedTime()
                                                .isBefore(
                                                        now().minus(properties.completedWindow())),
                                "售后期限已过");
                    List<OrderAfterSaleEvidence> drafts =
                            files.selectList(
                                    new LambdaQueryWrapper<OrderAfterSaleEvidence>()
                                            .eq(OrderAfterSaleEvidence::getOrderId, order.getId())
                                            .isNull(OrderAfterSaleEvidence::getBoundAfterSaleId)
                                            .ne(OrderAfterSaleEvidence::getStatus, "RETIRED")
                                            .last("LIMIT 5 FOR UPDATE"));
                    require(drafts.size() < 5, "每次售后最多保留5份未提交凭证");
                    OrderAfterSaleEvidence file = new OrderAfterSaleEvidence();
                    file.setUserId(userId);
                    file.setOrderId(command.orderId());
                    file.setRequestNo(command.requestNo());
                    file.setRequestDigest(digest);
                    file.setStorageKey(UUID.randomUUID().toString().replace("-", "") + ".bin");
                    file.setStatus("RESERVED");
                    file.setContentType(command.contentType());
                    file.setByteSize(command.byteSize());
                    file.setContentSha256(command.contentSha256());
                    file.setCreateTime(now());
                    file.setUpdateTime(now());
                    require(files.insert(file) == 1, "凭证权限登记失败");
                    return EvidenceVoMapper.INSTANCE.permit(file);
                });
    }

    public EvidencePermitVO ready(Long userId, Long fileId) {
        require(ready, "私有凭证权限索引尚未迁移");
        var hint = files.selectById(fileId);
        require(hint != null && Objects.equals(hint.getUserId(), userId), "凭证不存在或无权操作");
        return transactions.execute(
                tx -> {
                    lockOwned(userId, hint.getOrderId());
                    var file = lock(fileId);
                    // 迟到的文件落盘确认拿到墓碑后清理私有字节，不得复活已撤销的索引。
                    if ("RETIRED".equals(file.getStatus()))
                        return EvidenceVoMapper.INSTANCE.permit(file);
                    require(Set.of("RESERVED", "READY").contains(file.getStatus()), "凭证状态无法确认");
                    if ("RESERVED".equals(file.getStatus())) {
                        require(
                                files.update(
                                                null,
                                                new UpdateWrapper<OrderAfterSaleEvidence>()
                                                        .eq("id", fileId)
                                                        .set("status", "READY")
                                                        .set("update_time", now()))
                                        == 1,
                                "凭证写入确认失败");
                        file.setStatus("READY");
                    }
                    return EvidenceVoMapper.INSTANCE.permit(file);
                });
    }

    public EvidencePermitVO permit(String role, Long actorId, Long fileId) {
        require(ready, "私有凭证权限索引尚未迁移");
        require(
                actorId != null
                        && actorId > 0
                        && role != null
                        && Set.of("USER", "MERCHANT", "ADMIN").contains(role),
                "无权访问凭证");
        var file = files.selectById(fileId);
        require(file != null && "READY".equals(file.getStatus()), "凭证不存在或尚未就绪");
        Order order = orders.selectById(file.getOrderId());
        require(order != null, "原订单不存在");
        if ("USER".equals(role))
            require(
                    Objects.equals(file.getUserId(), actorId)
                            && Objects.equals(order.getUserId(), actorId),
                    "无权读取凭证");
        else {
            require(file.getBoundAfterSaleId() != null, "尚未提交的凭证仅本人可读");
            if ("MERCHANT".equals(role)) {
                var response = merchants.listActiveMerchantIds(actorId);
                if (response == null || response.getCode() != 200 || response.getData() == null)
                    throw BusinessException.fromResult(response, "凭证商家权限未确认");
                require(response.getData().contains(order.getMerchantId()), "无权读取凭证");
            }
        }
        return EvidenceVoMapper.INSTANCE.permit(file);
    }

    public EvidencePermitVO retire(Long userId, Long fileId) {
        require(ready, "私有凭证权限索引尚未迁移");
        var hint = files.selectById(fileId);
        require(hint != null && Objects.equals(hint.getUserId(), userId), "凭证不存在或无权操作");
        return transactions.execute(
                tx -> {
                    lockOwned(userId, hint.getOrderId());
                    var file = lock(fileId);
                    require(file.getBoundAfterSaleId() == null, "已提交凭证不能删除");
                    require(
                            files.update(
                                            null,
                                            new UpdateWrapper<OrderAfterSaleEvidence>()
                                                    .eq("id", fileId)
                                                    .set("status", "RETIRED")
                                                    .set("update_time", now()))
                                    == 1,
                            "凭证撤销失败");
                    file.setStatus("RETIRED");
                    return EvidenceVoMapper.INSTANCE.permit(file);
                });
    }

    /** 申请事务已持有订单锚点，禁止其他上传者、其他订单或未落盘的文件成为审核依据。 */
    void validateAndBind(Long userId, Long orderId, Long saleId, List<Long> fileIds) {
        validate(userId, orderId, fileIds);
        for (Long id : fileIds.stream().sorted().toList()) {
            require(
                    files.update(
                                    null,
                                    new UpdateWrapper<OrderAfterSaleEvidence>()
                                            .eq("id", id)
                                            .set("bound_after_sale_id", saleId)
                                            .set("update_time", now()))
                            == 1,
                    "凭证绑定失败");
        }
    }

    void validate(Long userId, Long orderId, List<Long> fileIds) {
        if (fileIds.isEmpty()) return;
        require(ready, "私有凭证访问能力尚未迁移");
        require(
                fileIds.size() <= 5
                        && fileIds.stream().allMatch(id -> id != null && id > 0)
                        && new HashSet<>(fileIds).size() == fileIds.size(),
                "凭证数量无效");
        for (Long id : fileIds.stream().sorted().toList()) {
            var file = lock(id);
            require(
                    file != null
                            && "READY".equals(file.getStatus())
                            && Objects.equals(file.getOrderId(), orderId)
                            && Objects.equals(file.getUserId(), userId)
                            && file.getBoundAfterSaleId() == null,
                    "凭证归属不符、已提交或尚未就绪");
        }
    }

    private Order lockOwned(Long userId, Long orderId) {
        Order order = orders.lockById(orderId);
        require(order != null && Objects.equals(order.getUserId(), userId), "无权操作原订单");
        require(
                fulfillment.lock(orderId) != null && accounts.lock(orderId) != null,
                "原订单未使用独立售后协议");
        return order;
    }

    private OrderAfterSaleEvidence lock(Long id) {
        return files.selectOne(
                new LambdaQueryWrapper<OrderAfterSaleEvidence>()
                        .eq(OrderAfterSaleEvidence::getId, id)
                        .last("FOR UPDATE"));
    }

    private static String hash(Object value) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(value.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), clock.getZone());
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new BusinessException(403, message);
    }
}
