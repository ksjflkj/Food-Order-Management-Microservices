<template>
    <div class="console-page merchant-polish shop-manage-page">
        <ConsolePageHeader title="店铺管理" description="维护店铺资料、审核状态和营业状态" :icon="Shop">
            <template #actions>
                <el-button type="primary" @click="openApply">
                    <el-icon><Plus /></el-icon>申请新店铺
                </el-button>
            </template>
        </ConsolePageHeader>

        <el-card class="main-card" shadow="never">
            <p class="table-scroll-hint">表格可左右滑动查看完整信息与操作</p>
            <AsyncState v-if="tableLoading || loadError" :loading="tableLoading" :error="loadError" title="店铺资料加载失败" @retry="loadData" />
            <el-table v-else
                :data="tableData" 
                style="width: 100%"
                row-class-name="custom-table-row"
                header-cell-class-name="custom-header-cell"
            >
                <template #empty>
                    <el-empty description="暂无店铺数据，快去申请一家吧~" :image-size="120" />
                </template>
                
                <el-table-column label="店铺信息" min-width="250">
                    <template #default="{ row }">
                        <div class="shop-info-cell">
                            <el-image 
                                v-if="row.shopLogo" 
                                :src="row.shopLogo"
                                :alt="row.shopName"
                                class="shop-avatar" 
                                fit="cover" 
                            >
                                <template #error>
                                    <div class="image-slot fallback"><el-icon><Picture /></el-icon></div>
                                </template>
                            </el-image>
                            <div v-else class="shop-avatar fallback"><el-icon><Shop /></el-icon></div>
                            <div class="info-content">
                                <div class="shop-name-row">
                                    <span class="shop-name">{{ row.shopName }}</span>
                                    <el-tag type="warning" effect="plain" v-if="row.rating" round class="rating-tag">
                                        <div class="rating-content">
                                            <el-icon><StarFilled /></el-icon>
                                            <span>{{ row.rating.toFixed(1) }}</span>
                                        </div>
                                    </el-tag>
                                </div>
                                <div class="shop-create-time">申请时间: {{ row.createTime }}</div>
                            </div>
                        </div>
                    </template>
                </el-table-column>

                <el-table-column label="联系方式" min-width="180">
                    <template #default="{ row }">
                        <div class="contact-cell">
                            <div class="contact-item"><el-icon><Phone /></el-icon> {{ row.phone }}</div>
                            <div class="contact-item address-text" :title="row.address"><el-icon><Location /></el-icon> {{ row.address }}</div>
                        </div>
                    </template>
                </el-table-column>

                <el-table-column label="审核状态" width="110" align="center">
                    <template #default="{ row }">
                        <el-tag :type="getStatusType(row.status)" effect="light" round size="large">
                            {{ getStatusText(row.status) }}
                        </el-tag>
                    </template>
                </el-table-column>

                <el-table-column label="营业状态" width="130" align="center">
                    <template #default="{ row }">
                        <template v-if="row.status === 1">
                            <el-switch
                                v-model="row.isOpen"
                                :active-value="1"
                                :inactive-value="0"
                                active-text="营业"
                                inactive-text="打烊"
                                inline-prompt
                                :aria-label="`${row.shopName}营业状态`"
                                :loading="statusChangingId === row.id"
                                :disabled="statusChangingId !== null"
                                active-color="var(--success)"
                                inactive-color="var(--gray-400)"
                                @change="(val) => handleToggleOpen(row, val)"
                            />
                        </template>
                        <span v-else class="inactive-placeholder">—</span>
                    </template>
                </el-table-column>

                <el-table-column label="操作" width="250" align="center" fixed="right">
                    <template #default="{ row }">
                        <div class="action-buttons">
                            <el-button plain round size="small" type="primary" @click="openEdit(row)">
                                <el-icon><Edit /></el-icon> 编辑
                            </el-button>
                            <el-button v-if="row.status === 1" plain round size="small" @click="ruleMerchant = row; showRules = true">经营规则</el-button>
                        </div>
                    </template>
                </el-table-column>
            </el-table>
        </el-card>

        <BusinessRuleDialog v-model="showRules" :merchant="ruleMerchant" />

        <!-- 申请新店铺对话框 -->
        <AppDialog 
            class="merchant-polish-dialog"
            v-model="showForm" 
            :title="isEdit ? '编辑店铺信息' : '申请新店铺'" 
            :subtitle="isEdit ? '更新店铺资料与联系方式' : '提交商户入驻材料与营业信息'"
            :icon="Shop"
            width="640px" 
            :confirm-loading="loading"
            :confirm-text="isEdit ? '保存更改' : '提交申请'"
            @confirm="handleSubmit"
        >
            <el-form 
                ref="formRef" 
                :model="form" 
                :rules="rules" 
                label-position="top"
                size="large"
            >
                <div class="form-row">
                    <el-form-item label="店铺名称" prop="shopName" class="flex-1">
                        <el-input v-model="form.shopName" placeholder="请输入店铺名称">
                            <template #prefix><el-icon><Shop /></el-icon></template>
                        </el-input>
                    </el-form-item>
                    <el-form-item label="联系电话" prop="phone" class="flex-1">
                        <el-input v-model="form.phone" placeholder="请输入联系电话">
                            <template #prefix><el-icon><Phone /></el-icon></template>
                        </el-input>
                    </el-form-item>
                </div>
                
                <el-form-item label="店铺Logo" prop="shopLogo">
                    <!-- 输入框 + 上传按鈕 -->
                    <div class="logo-input-row">
                        <el-input v-model="form.shopLogo" placeholder="请输入带 http/https 的图片直链地址" style="flex:1">
                            <template #prefix><el-icon><Picture /></el-icon></template>
                        </el-input>
                        <el-upload
                            :show-file-list="false"
                            accept="image/*"
                            :before-upload="handleLogoUpload"
                        >
                            <el-button type="primary" plain :loading="uploading">
                                <el-icon><UploadFilled /></el-icon>
                                &nbsp;上传图片
                            </el-button>
                        </el-upload>
                    </div>

                    <!-- 实时预览区域 -->
                    <div class="logo-preview-area">
                        <div v-if="form.shopLogo" class="preview-wrapper">
                            <img
                                :src="resolveImageUrl(form.shopLogo)"
                                class="preview-img"
                                alt="预览"
                                width="120"
                                height="120"
                                @load="previewOk = true; previewFail = false"
                                @error="previewFail = true; previewOk = false"
                            />
                            <div v-if="previewOk" class="preview-badge ok"><el-icon><CircleCheck /></el-icon>图片可正常显示</div>
                            <div v-if="previewFail" class="preview-badge fail"><el-icon><WarningFilled /></el-icon>链接无法显示，可能有防盗链或地址有误</div>
                        </div>
                        <div v-else class="preview-placeholder">
                            <el-icon :size="28"><Picture /></el-icon>
                            <span>输入图片地址或上传后自动预览</span>
                        </div>

                        <div class="sample-links">
                            <span class="sample-label">示例图片（点击使用）：</span>
                            <span
                                v-for="s in sampleImages"
                                :key="s.url"
                                class="sample-chip"
                                @click="form.shopLogo = s.url"
                            >{{ s.label }}</span>
                        </div>
                    </div>
                </el-form-item>
                
                <el-form-item label="详细地址" prop="address">
                    <el-input v-model="form.address" placeholder="请输入真实的门牌号地址">
                        <template #prefix><el-icon><Location /></el-icon></template>
                    </el-input>
                </el-form-item>
                
                <el-form-item label="地图位置">
                    <MerchantLocationField v-if="showForm" v-model="location" :address="form.address" :disabled="loading" />
                </el-form-item>

                <el-form-item label="营业执照" prop="businessLicense">
                    <el-input v-model="form.businessLicense" placeholder="营业执照编号或扫描件URL" :disabled="isEdit">
                        <template #prefix><el-icon><Document /></el-icon></template>
                    </el-input>
                </el-form-item>
                
                <el-form-item label="店铺介绍" prop="description">
                    <el-input 
                        v-model="form.description" 
                        type="textarea" 
                        :rows="4" 
                        placeholder="向顾客介绍一下你的店铺吧..." 
                        maxlength="200"
                        show-word-limit
                        resize="none"
                    />
                </el-form-item>
            </el-form>
        </AppDialog>
    </div>
</template>

<script setup>
import { ref, reactive, onMounted, computed } from 'vue'
import AsyncState from '@/components/common/AsyncState.vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import AppDialog from '@/components/common/AppDialog.vue'
import BusinessRuleDialog from '@/components/merchant/BusinessRuleDialog.vue'
import MerchantLocationField from '@/components/business/MerchantLocationField.vue'
import { locationPayload, merchantLocation } from '@/utils/merchantLocation'
import { getAllMyMerchants, applyMerchant, updateMyMerchant, toggleShopOpen } from '@/api/merchant'
import { authFetch } from '@/utils/authSession'
import { Shop, Plus, Picture, UploadFilled, StarFilled, Phone, Location, Edit, Document, CircleCheck, WarningFilled } from '@element-plus/icons-vue'
import ConsolePageHeader from '@/components/common/ConsolePageHeader.vue'

const tableData = ref([])
const tableLoading = ref(true)
const loadError = ref('')
const showForm = ref(false)
const showRules = ref(false)
const ruleMerchant = ref(null)
const loading = ref(false)
const statusChangingId = ref(null)
const formRef = ref(null)
const location = ref(null)
const isEdit = ref(false)
const previewOk = ref(false)
const previewFail = ref(false)
const uploading = ref(false)

const resolveImageUrl = (url) => {
    if (!url) return ''
    if (url.startsWith('/static/')) return url
    return url
}

// 上传店铺Logo
const handleLogoUpload = async (file) => {
    uploading.value = true
    try {
        const formData = new FormData()
        formData.append('file', file)
        const res = await authFetch('/api/upload/image', {
            method: 'POST',
            body: formData
        })
        const data = await res.json()
        if (data.code === 200) {
            form.shopLogo = data.data
            previewOk.value = true
            previewFail.value = false
            ElMessage.success('图片上传成功')
        } else {
            ElMessage.error(data.message || '上传失败')
        }
    } catch (e) {
        ElMessage.error('上传失败，请检查网络')
    } finally {
        uploading.value = false
    }
    return false  // 阻止 el-upload 自动上传
}

// 幽默当切换 Logo URL 时重置预览状态
const resetPreview = () => {
    previewOk.value = false
    previewFail.value = false
}

const sampleImages = [
    { label: '米粉小吃', url: 'https://picsum.photos/seed/food1/200/200' },
    { label: '太阳钓鱼', url: 'https://picsum.photos/seed/fish/200/200' },
    { label: '咶嘿咖啡', url: 'https://picsum.photos/seed/cafe/200/200' },
    { label: '花圆蔚饥', url: 'https://picsum.photos/seed/pizza/200/200' },
]

const form = reactive({
    id: null,
    shopName: '',
    shopLogo: '',
    phone: '',
    address: '',
    businessLicense: '',
    description: '',
    status: null
})

const rules = computed(() => ({
    shopName: [{ required: true, message: '请输入店铺名称', trigger: 'blur' }],
    phone: [{ required: true, message: '请输入联系电话', trigger: 'blur' }],
    address: [{ required: true, message: '请输入店铺地址', trigger: 'blur' }],
    businessLicense: isEdit.value ? [] : [{ required: true, message: '请输入营业执照编号', trigger: 'blur' }]
}))

const getStatusType = (status) => {
    const map = {
        0: 'warning',   // 待审核
        1: 'success',   // 审核通过（正常）
        2: 'danger',    // 禁用/封停
        3: 'info'       // 已驳回入驻
    }
    return map[status] || 'info'
}

const getStatusText = (status) => {
    const map = {
        0: '待审核',
        1: '已通过',
        2: '已禁用',
        3: '已驳回'
    }
    return map[status] || '未知'
}

const loadData = async () => {
    tableLoading.value = true
    loadError.value = ''
    try {
        const res = await getAllMyMerchants()
        if (res.code !== 200) throw new Error(res.message || '店铺资料加载失败')
        if (res.code === 200) {
            tableData.value = res.data || []
        }
    } catch (error) {
        loadError.value = error.message || '店铺资料加载失败，请重新加载'
        ElMessage.error('加载失败')
    } finally {
        tableLoading.value = false
    }
}

const openApply = () => {
    isEdit.value = false
    location.value = null
    resetPreview()
    Object.keys(form).forEach(key => {
        form[key] = key === 'status' ? null : ''
    })
    showForm.value = true
}

const openEdit = (row) => {
    isEdit.value = true
    resetPreview()
    form.id = row.id
    form.shopName = row.shopName || ''
    form.shopLogo = row.shopLogo || ''
    form.phone = row.phone || ''
    form.address = row.address || ''
    location.value = merchantLocation(row)
    form.businessLicense = row.businessLicense || ''
    form.description = row.description || ''
    form.status = row.status
    showForm.value = true
}

const handleSubmit = async () => {
    if (!formRef.value) return
    try {
        await formRef.value.validate()
        loading.value = true
        
        if (isEdit.value) {
            const res = await updateMyMerchant({ ...form, ...locationPayload(location.value) })
            if (res.code === 200) {
                ElMessage.success('更新成功')
                showForm.value = false
                loadData()
            } else {
                ElMessage.error(res.message || '更新失败')
            }
        } else {
            const res = await applyMerchant({ ...form, ...locationPayload(location.value) })
            if (res.code === 200) {
                ElMessage.success('申请提交成功，请等待管理员审核')
                showForm.value = false
                loadData()
            } else {
                ElMessage.error(res.message || '提交失败')
            }
        }
    } catch (error) {
        ElMessage.error(isEdit.value ? '更新失败' : '提交失败')
    } finally {
        loading.value = false
    }
}

const handleToggleOpen = async (row, newVal) => {
    if (statusChangingId.value !== null) return
    const willOpen = newVal === 1
    const text = willOpen ? '开始营业' : '暂停营业（打烊）'
    try {
        await ElMessageBox.confirm(`确定要${text}吗？`, '营业状态切换', {
            type: 'warning',
            confirmButtonText: '确认',
            cancelButtonText: '取消'
        })
        statusChangingId.value = row.id
        const res = await toggleShopOpen(row.id, willOpen)
        ElMessage.success(res.message)
        await loadData()
    } catch (error) {
        // 用户取消，把 switch 视图回滚
        row.isOpen = willOpen ? 0 : 1
        if (error !== 'cancel') {
            ElMessage.error(error.message || '操作失败')
        }
    } finally {
        statusChangingId.value = null
    }
}

onMounted(() => {
    loadData()
})
</script>

<style scoped>
.shop-manage-page {
    min-height: 100%;
}
.main-card {
    border: 1px solid var(--border-default);
    border-radius: var(--radius-md);
    background: var(--surface-raised);
}
:deep(.custom-header-cell) {
    background-color: var(--surface-soft) !important;
    color: var(--text-secondary);
    font-weight: 600;
    border-bottom: 1px solid var(--border-default);
    padding: 12px 0;
}
:deep(.el-table__row) {
    transition: background-color var(--duration-fast) var(--ease-out);
}
:deep(.el-table__row:hover > td) {
    background-color: var(--surface-hover) !important;
}

.shop-info-cell {
    display: flex;
    align-items: center;
    gap: 16px;
    padding: 8px 0;
}
.shop-avatar {
    width: 80px;
    height: 80px;
    border-radius: 8px;
    flex-shrink: 0;
    border: 1px solid var(--border-default);
}
.fallback {
    background: var(--surface-soft);
    display: flex;
    align-items: center;
    justify-content: center;
    color: var(--text-secondary);
    font-size: 32px;
}
.image-slot {
    width: 100%;
    height: 100%;
}
.info-content {
    display: flex;
    flex-direction: column;
    justify-content: center;
    gap: 6px;
}
.shop-name-row {
    display: flex;
    align-items: center;
    gap: 8px;
}
.shop-name {
    font-size: 18px;
    font-weight: bold;
    color: var(--text-primary);
}
.rating-tag {
    height: 26px;
    padding: 0 12px;
    display: inline-flex;
    align-items: center;
}
.rating-content {
    display: flex;
    align-items: center;
    gap: 4px;
    font-size: 13px;
    font-weight: bold;
}
.shop-create-time {
    font-size: 12px;
    color: var(--text-secondary);
}
.contact-cell {
    display: flex;
    flex-direction: column;
    gap: 6px;
    color: var(--text-secondary);
    font-size: 14px;
}
.contact-item {
    display: flex;
    align-items: center;
    gap: 6px;
}
.contact-item .el-icon {
    color: var(--text-secondary);
}
.inactive-placeholder {
    color: var(--text-secondary);
    font-size: 13px;
}
.address-text {
    width: 100%;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
}
.action-buttons {
    display: flex;
    gap: 8px;
    justify-content: center;
    align-items: center;
}

.form-row {
    display: flex;
    gap: 24px;
}
.flex-1 {
    flex: 1;
}

/* --- Logo 输入行 --- */
.logo-input-row {
    display: flex;
    gap: 10px;
    align-items: center;
    width: 100%;
}

/* --- Logo 预览区 --- */
.logo-preview-area {
    margin-top: 10px;
    display: flex;
    flex-direction: column;
    gap: 10px;
}
.preview-wrapper {
    position: relative;
    width: 120px;
}
.preview-img {
    width: 120px;
    height: 120px;
    object-fit: cover;
    border-radius: 10px;
    border: 1px solid var(--border-default);
    display: block;
}
.preview-badge {
    position: absolute;
    bottom: -8px;
    left: 50%;
    transform: translateX(-50%);
    white-space: nowrap;
    font-size: 11px;
    padding: 2px 8px;
    border-radius: 999px;
    font-weight: 600;
    display: inline-flex;
    align-items: center;
    gap: 4px;
}
.preview-badge.ok {
    background: var(--status-success-soft);
    color: var(--text-success);
    border: 1px solid color-mix(in srgb, var(--success) 24%, var(--border-default));
}
.preview-badge.fail {
    background: var(--status-danger-soft);
    color: var(--text-danger);
    border: 1px solid var(--status-danger-border);
}
.preview-placeholder {
    width: 120px;
    height: 120px;
    border-radius: 10px;
    border: 1px dashed var(--border-strong);
    background: var(--surface-soft);
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    gap: 6px;
    color: var(--text-secondary);
    font-size: 12px;
}
.sample-links {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 8px;
    margin-top: 4px;
}
.sample-label {
    font-size: 12px;
    color: var(--text-secondary);
}
.sample-chip {
    font-size: 12px;
    padding: 3px 10px;
    border-radius: 999px;
    background: var(--surface-soft);
    color: var(--text-secondary);
    cursor: pointer;
    transition: color var(--duration-fast) var(--ease-out),
        background-color var(--duration-fast) var(--ease-out),
        border-color var(--duration-fast) var(--ease-out);
    border: 1px solid var(--border-default);
}
.sample-chip:hover {
    background: var(--brand-50);
    color: var(--text-brand);
    border-color: var(--brand-100);
}

:deep(.custom-dialog .el-dialog__header) {
    margin-right: 0;
    padding-bottom: 20px;
    border-bottom: 1px solid var(--border-subtle);
}
:deep(.custom-dialog .el-dialog__title) {
    font-weight: 600;
}
:deep(.custom-dialog .el-dialog__footer) {
    border-top: 1px solid var(--border-subtle);
    padding-top: 20px;
}

@media (max-width: 720px) {
    .form-row,
    .logo-input-row {
        align-items: stretch;
        flex-direction: column;
    }

    .shop-info-cell {
        align-items: flex-start;
    }

    .shop-avatar {
        width: 64px;
        height: 64px;
    }
}
</style>
