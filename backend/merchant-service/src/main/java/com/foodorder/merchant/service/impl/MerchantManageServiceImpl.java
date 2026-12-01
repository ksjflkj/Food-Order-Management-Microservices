package com.foodorder.merchant.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.foodorder.common.exception.BusinessException;
import com.foodorder.merchant.client.dto.NotificationCreateDTO;
import com.foodorder.merchant.dto.MerchantSaveDTO;
import com.foodorder.merchant.entity.Merchant;
import com.foodorder.merchant.mapper.MerchantMapper;
import com.foodorder.merchant.service.MerchantBrowseCache;
import com.foodorder.merchant.service.MerchantManageService;
import com.foodorder.merchant.service.MerchantSummaryCache;
import com.foodorder.merchant.vo.MerchantManageVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

@Service
public class MerchantManageServiceImpl implements MerchantManageService {
    private static final int STATUS_PENDING = 0;
    private static final int STATUS_APPROVED = 1;
    private static final int STATUS_DISABLED = 2;

    private final MerchantMapper merchantMapper;
    private final MerchantNotificationPublisher notificationPublisher;
    private final MerchantSummaryCache summaryCache;
    private final MerchantBrowseCache browseCache;

    public MerchantManageServiceImpl(MerchantMapper merchantMapper, MerchantNotificationPublisher notificationPublisher) {
        this(merchantMapper, notificationPublisher, null, null);
    }

    // 摘要/浏览缓存作为可空依赖：既有单测用上面的双参构造器，缓存行为可整体关闭
    @Autowired
    public MerchantManageServiceImpl(
            MerchantMapper merchantMapper,
            MerchantNotificationPublisher notificationPublisher,
            MerchantSummaryCache summaryCache,
            MerchantBrowseCache browseCache) {
        this.merchantMapper = merchantMapper;
        this.notificationPublisher = notificationPublisher;
        this.summaryCache = summaryCache;
        this.browseCache = browseCache;
    }

    @Override
    public List<MerchantManageVO> listApprovedMerchants(Long userId) {
        return MerchantVoMapper.INSTANCE.toManageList(merchantMapper.selectList(new LambdaQueryWrapper<Merchant>()
                .eq(Merchant::getUserId, userId)
                .eq(Merchant::getStatus, 1)
                .orderByDesc(Merchant::getCreateTime)));
    }

    @Override
    public List<MerchantManageVO> listAllMerchants(Long userId) {
        return MerchantVoMapper.INSTANCE.toManageList(merchantMapper.selectList(new LambdaQueryWrapper<Merchant>()
                .eq(Merchant::getUserId, userId)
                .orderByDesc(Merchant::getCreateTime)));
    }

    /**
     * 提交开店申请。
     *
     * <p>同一用户同时只允许有一条待审申请：原实现只校验字段就 insert + 通知管理员，
     * 循环提交即可把审核列表和管理员通知刷爆，且每条都是要人工核验的真实待办。
     *
     * <p>限制刻意只看待审那条，不看已过审的数量——平台支持一个用户开多家店
     * （{@code listApprovedMerchants} 返回 List），按总数封顶会拦住正常的连锁扩店。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void apply(Long userId, MerchantSaveDTO dto) {
        requireShopName(dto);
        requireBusinessLicense(dto);
        MerchantLocationPolicy.validate(dto);
        requireNoPendingApplication(userId);
        Merchant merchant = new Merchant();
        merchant.setUserId(userId);
        copyEditableFields(dto, merchant);
        merchant.setStatus(0);
        merchant.setIsOpen(1);
        merchant.setRating(new BigDecimal("5.0"));
        merchantMapper.insert(merchant);
        // 自增 id 可能曾被遍历并写入空值墓碑；申请成功后清掉，避免摘要接口短时报"商家不存在"
        if (summaryCache != null) {
            summaryCache.evict(merchant.getId());
        }
        notifyMerchantApplication(merchant);
    }

    /**
     * 商家编辑自己的店铺资料。
     *
     * <p>营业执照是审核的唯一凭证，因此换照必须重新走审核，不能就地生效：
     * 原实现把 businessLicense 和店名、电话一样当普通展示字段回写，已过审商家可以
     * 用一张合规执照通过审核、再静默替换成伪造/过期/他人的执照，status 仍是 1，
     * 平台侧看不到任何异常 —— 资质审核形同虚设。现在换照会把店铺打回待审(0) 并下架，
     * 由管理员重新核验；停用中(2) 的店铺直接拒绝换照，否则等于给了它一条
     * 「换张执照 → 变待审 → 重新过审」的洗白路径，绕过停用处罚。
     *
     * <p>写入用列级条件 UPDATE 而不是 {@code updateById} 整行回写：rating 由
     * review-service 异步刷新、status/isOpen 可能被管理员并发改动，整行回写会把读取
     * 时的旧快照一并写回，覆盖这期间的变更（与 {@code updateRatingById} 上记录的同一类问题）。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateOwnMerchant(Long userId, MerchantSaveDTO dto) {
        if (dto == null || dto.getId() == null) {
            throw new BusinessException("店铺不存在或无权操作");
        }
        // 先鉴权、再校验字段：反过来的话，越权访问他人店铺会因为报文里少个字段而
        // 先报「营业执照不能为空」，把「无权操作」这个真正的结论盖掉。
        Merchant existing = requireOwnMerchant(userId, dto.getId());
        requireShopName(dto);
        // 更新接口的 DTO 同样标了 @NotBlank，这里补一道服务层校验：执照已是安全相关字段，
        // 不能再走「传空就悄悄保留旧值」的老路 —— 那正是换照被忽视的入口。
        requireBusinessLicense(dto);
        MerchantLocationPolicy.validate(dto);

        String submittedLicense = normalizeLicense(dto.getBusinessLicense());
        boolean licenseChanged = !Objects.equals(submittedLicense, normalizeLicense(existing.getBusinessLicense()));
        if (licenseChanged && isStatus(existing, STATUS_DISABLED)) {
            throw new BusinessException("店铺已被停用，无法更换营业执照，请联系平台处理");
        }
        // 只有「已过审」才需要打回重审：待审(0)/已驳回(3) 本来就没有生效的审核结论，
        // 换照按普通编辑处理即可，不必额外通知管理员。
        boolean requiresReaudit = licenseChanged && isStatus(existing, STATUS_APPROVED);

        LambdaUpdateWrapper<Merchant> update = new LambdaUpdateWrapper<Merchant>()
                .eq(Merchant::getId, existing.getId())
                .eq(Merchant::getUserId, userId)
                .set(Merchant::getShopName, dto.getShopName())
                .set(Merchant::getShopLogo, dto.getShopLogo())
                .set(Merchant::getAddress, dto.getAddress())
                .set(Merchant::getPhone, dto.getPhone())
                .set(Merchant::getDescription, dto.getDescription())
                // 存归一化后的值：比对用 trim 过的串，写入却存原串的话，
                // 库里会攒下前后空格，且存的和比过的不是同一个值。
                .set(Merchant::getBusinessLicense, submittedLicense);
        if (MerchantLocationPolicy.hasLocation(dto)) {
            update.set(Merchant::getLongitude, dto.getLongitude())
                    .set(Merchant::getLatitude, dto.getLatitude())
                    .set(Merchant::getCoordinateSystem, dto.getCoordinateSystem());
        } else if (dto.isClearLocation() || !Objects.equals(dto.getAddress(), existing.getAddress())) {
            // 旧客户端未传坐标时保留原位置，但换地址后不能继续把顾客导航到旧门店。
            update.set(Merchant::getLongitude, null)
                    .set(Merchant::getLatitude, null)
                    .set(Merchant::getCoordinateSystem, null);
        }
        if (requiresReaudit) {
            // 条件里带上读取时的状态：若管理员在这中间已经停用了店铺，
            // 这条 UPDATE 匹配不到行，宁可让商家重试，也不能把 2 覆盖成 0。
            update.eq(Merchant::getStatus, STATUS_APPROVED)
                    .set(Merchant::getStatus, STATUS_PENDING)
                    .set(Merchant::getIsOpen, 0);
        }

        int updated = merchantMapper.update(null, update);
        if (updated <= 0) {
            throw new BusinessException("店铺状态已变更，请刷新后重试");
        }
        // 店名/logo 进入跨服务摘要缓存与用户端详情缓存，更新成功后立即失效。
        if (summaryCache != null) {
            summaryCache.evict(existing.getId());
        }
        if (browseCache != null) {
            browseCache.evictDetail(existing.getId());
        }
        if (requiresReaudit) {
            notifyBusinessLicenseChanged(existing.getId(), dto.getShopName());
        }
    }

    @Override
    public void toggleOpen(Long userId, Long merchantId, boolean open) {
        Merchant existing = requireOwnMerchant(userId, merchantId);
        if (!isStatus(existing, STATUS_APPROVED)) {
            throw new BusinessException("店铺未审核通过，不能切换营业状态");
        }
        // 只 set is_open 一列，并把「已过审」写进条件。整行回写会把读取时的 status/businessLicense
        // 旧快照一并写回：商家并发发起「换执照」+「开门营业」两个请求时，后者足以把前者刚打回的
        // 待审状态和旧执照一起复原，等于自己撤销了强制重审（同时也会覆盖 review-service 的评分刷新）。
        int updated = merchantMapper.update(null, new LambdaUpdateWrapper<Merchant>()
                .eq(Merchant::getId, existing.getId())
                .eq(Merchant::getUserId, userId)
                .eq(Merchant::getStatus, STATUS_APPROVED)
                .set(Merchant::getIsOpen, open ? 1 : 0));
        if (updated <= 0) {
            throw new BusinessException("店铺状态已变更，请刷新后重试");
        }
    }

    private Merchant requireOwnMerchant(Long userId, Long merchantId) {
        Merchant merchant = merchantMapper.selectById(merchantId);
        if (merchant == null || !userId.equals(merchant.getUserId())) {
            throw new BusinessException("店铺不存在或无权操作");
        }
        return merchant;
    }

    private void requireShopName(MerchantSaveDTO dto) {
        if (dto == null || !StringUtils.hasText(dto.getShopName())) {
            throw new BusinessException("店铺名称不能为空");
        }
    }

    private void requireNoPendingApplication(Long userId) {
        if (merchantMapper.selectCount(new LambdaQueryWrapper<Merchant>()
                .eq(Merchant::getUserId, userId)
                .eq(Merchant::getStatus, STATUS_PENDING)) > 0) {
            throw new BusinessException("您有开店申请正在审核中，请等待审核结果");
        }
    }

    private void requireBusinessLicense(MerchantSaveDTO dto) {
        if (dto == null || !StringUtils.hasText(dto.getBusinessLicense())) {
            throw new BusinessException("营业执照不能为空");
        }
    }

    private boolean isStatus(Merchant merchant, int status) {
        return merchant.getStatus() != null && merchant.getStatus() == status;
    }

    /**
     * 比对执照是否真的变了，而不是「DTO 里带了执照」就当换照：
     * {@code MerchantSaveDTO.businessLicense} 是 @NotBlank，商家改个电话也必须把
     * 页面上读到的原执照一起提交，用「是否非空」判断会让每次编辑都误触发重审。
     */
    private String normalizeLicense(String license) {
        return license == null ? null : license.trim();
    }

    /**
     * 只服务于入驻申请（更新路径已改走列级条件 UPDATE，见 {@link #updateOwnMerchant}）。
     * 执照在这里无条件写入：调用方 {@code apply} 已先做 requireBusinessLicense 校验，
     * 原来的「传空则保留旧值」分支反而会让人误以为执照是可选字段。
     */
    private void copyEditableFields(MerchantSaveDTO dto, Merchant merchant) {
        merchant.setShopName(dto.getShopName());
        merchant.setShopLogo(dto.getShopLogo());
        merchant.setAddress(dto.getAddress());
        merchant.setLongitude(dto.getLongitude());
        merchant.setLatitude(dto.getLatitude());
        merchant.setCoordinateSystem(dto.getCoordinateSystem());
        merchant.setPhone(dto.getPhone());
        merchant.setDescription(dto.getDescription());
        merchant.setBusinessLicense(dto.getBusinessLicense());
    }

    private void notifyMerchantApplication(Merchant merchant) {
        notifyAdmin(merchant.getId(), "新的商家入驻申请",
                "商家「" + merchant.getShopName() + "」提交了入驻申请，请及时审核。", "INFO");
    }

    /**
     * 换照后必须让管理员知道：店铺此刻已被打回待审并下架，
     * 没有这条通知它只会静静躺在待审列表里，商家侧则表现为「保存后店铺莫名消失」。
     */
    private void notifyBusinessLicenseChanged(Long merchantId, String shopName) {
        notifyAdmin(merchantId, "商家更换营业执照，待重新审核",
                "商家「" + shopName + "」更换了营业执照，店铺已转为待审核并暂停对外展示，请核验新执照。",
                "WARNING");
    }

    private void notifyAdmin(Long merchantId, String title, String content, String level) {
        NotificationCreateDTO notification = new NotificationCreateDTO();
        notification.setReceiverType("ADMIN");
        notification.setCategory("MERCHANT_AUDIT");
        notification.setTitle(title);
        notification.setContent(content);
        notification.setBizType("MERCHANT");
        notification.setBizId(merchantId);
        notification.setLevel(level);
        notificationPublisher.enqueue(notification);
    }
}
