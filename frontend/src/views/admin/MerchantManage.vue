<template>
    <div class="console-page admin-polish merchant-manage-page">
        <ConsolePageHeader title="入驻商家管理" description="审核商户入驻申请并管理日常经营状态" :icon="Shop" />

        <el-card class="main-card" shadow="never">
            <!-- 搜索与工具栏 -->
            <div class="toolbar">
                <div class="filter-group">
                    <el-input v-model="query.shopName" placeholder="搜索店铺名称..." aria-label="搜索店铺名称" clearable class="filter-item search-input" @keyup.enter="handleSearch">
                        <template #prefix>
                            <el-icon><Search /></el-icon>
                        </template>
                    </el-input>
                    
                    <el-select v-model="query.status" placeholder="全部状态筛选" aria-label="筛选商家状态" clearable class="filter-item status-select" @change="handleSearch">
                        <el-option label="待审核" :value="0" />
                        <el-option label="正常经营" :value="1" />
                        <el-option label="已禁用" :value="2" />
                        <el-option label="已拒绝" :value="3" />
                    </el-select>
                    
                    <el-button class="search-btn" @click="handleSearch">
                        <el-icon><Search /></el-icon>查询
                    </el-button>
                </div>

                <div class="action-group">
                    <el-button @click="handleSearch" class="refresh-btn" plain>
                        <el-icon><Refresh /></el-icon>刷新数据
                    </el-button>
                </div>
            </div>

            <!-- 数据表格 -->
            <p class="table-scroll-hint">表格可左右滑动查看完整信息与操作</p>
            <AsyncState v-if="loading || loadError" :loading="loading" :error="loadError" title="商家列表加载失败" @retry="loadData" />
            <el-table v-else :data="tableData" class="data-table"
                      header-cell-class-name="merchant-table-header"
                      :row-style="{ height: '68px' }">
                
                <el-table-column prop="id" label="商户 ID" width="100" align="center">
                    <template #default="{ row }">
                        <span class="id-text">#{{ row.id }}</span>
                    </template>
                </el-table-column>
                
                <el-table-column label="店铺与位置信息" min-width="240">
                    <template #default="{ row }">
                        <div class="shop-info">
                            <div class="shop-avatar">
                                {{ row.shopName ? row.shopName.charAt(0).toUpperCase() : '铺' }}
                            </div>
                            <div class="shop-details">
                                <span class="shop-name">{{ row.shopName }}</span>
                                <span class="shop-address">
                                    <el-icon class="icon-map"><Location /></el-icon>{{ row.address || '该商户尚未填写地址' }}
                                </span>
                            </div>
                        </div>
                    </template>
                </el-table-column>
                
                <el-table-column prop="phone" label="联系电话" width="160">
                    <template #default="{ row }">
                        <span class="phone-text"><el-icon><Phone /></el-icon>{{ row.phone || '-' }}</span>
                    </template>
                </el-table-column>
                
                <el-table-column label="综合评分" width="120" align="center">
                    <template #default="{ row }">
                        <div v-if="row.rating && Number(row.rating) > 0" class="rating-cell">
                            <el-icon class="rating-icon"><StarFilled /></el-icon>
                            <span class="rating-score">{{ formatRating(row.rating) }}</span>
                        </div>
                        <div v-else class="no-rating">暂无评分</div>
                    </template>
                </el-table-column>
                
                <el-table-column label="当前经营状态" width="140" align="center">
                    <template #default="{ row }">
                        <el-tag :type="statusTagType(row.status)" effect="light" class="status-tag" round>
                            <span class="status-dot" :class="'dot-' + statusTagType(row.status)"></span>
                            {{ formatStatus(row.status) }}
                        </el-tag>
                    </template>
                </el-table-column>

                <el-table-column label="审核说明" min-width="220" show-overflow-tooltip>
                    <template #default="{ row }">
                        <span v-if="row.status === 3" class="reject-reason-cell">
                            {{ row.rejectReason || '未填写驳回理由' }}
                        </span>
                        <span v-else class="muted-cell">-</span>
                    </template>
                </el-table-column>
                
                <el-table-column prop="createTime" label="注册/申请时间" width="180" align="center">
                    <template #default="{ row }">
                        <span class="time-text">{{ row.createTime }}</span>
                    </template>
                </el-table-column>
                
                <el-table-column label="管理操作" width="220" align="center" fixed="right">
                    <template #default="{ row }">
                        <div class="row-actions">
                            <!-- 待审核状态 -->
                            <template v-if="row.status === 0">
                                <el-button
                                    size="small"
                                    type="success"
                                    class="action-btn"
                                    :loading="isRowActionLoading(row.id, 'approve')"
                                    :disabled="rowActionId !== null"
                                    @click="handleAudit(row.id, 1)"
                                >通过审核</el-button>
                                <el-button
                                    size="small"
                                    type="danger"
                                    plain
                                    class="action-btn"
                                    :loading="isRowActionLoading(row.id, 'reject')"
                                    :disabled="rowActionId !== null"
                                    @click="handleAudit(row.id, 3)"
                                >驳回入驻</el-button>
                            </template>
                            
                            <!-- 正常状态 -->
                            <template v-if="row.status === 1">
                                <el-button
                                    size="small"
                                    type="warning"
                                    plain
                                    class="action-btn"
                                    :loading="isRowActionLoading(row.id, 'disable')"
                                    :disabled="rowActionId !== null"
                                    @click="handleUpdateStatus(row.id, 2)"
                                >封停账号</el-button>
                            </template>
                            
                            <!-- 禁用状态 -->
                            <template v-if="row.status === 2">
                                <el-button
                                    size="small"
                                    type="primary"
                                    plain
                                    class="action-btn"
                                    :loading="isRowActionLoading(row.id, 'enable')"
                                    :disabled="rowActionId !== null"
                                    @click="handleUpdateStatus(row.id, 1)"
                                >解除封停</el-button>
                            </template>

                            <!-- 拒绝状态 -->
                            <template v-if="row.status === 3">
                                <span class="rejected-text">已驳回申请</span>
                            </template>
                        </div>
                    </template>
                </el-table-column>

                <template #empty>
                    <div class="empty-state">
                        <el-icon class="empty-icon"><OfficeBuilding /></el-icon>
                        <p class="empty-text">后台暂无查找到相关商户数据</p>
                    </div>
                </template>
            </el-table>

            <div class="pagination-container" v-if="!loading && !loadError && total > 0">
                <el-pagination 
                    v-model:current-page="query.current"
                    v-model:page-size="query.size"
                    :page-sizes="[10, 20, 50]"
                    background 
                    layout="total, sizes, prev, pager, next, jumper" 
                    :total="total" 
                    @size-change="loadData"
                    @current-change="handlePageChange" />
            </div>
        </el-card>
    </div>
</template>

<script setup>
import { ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getMerchantPage, auditMerchant, updateMerchantStatus } from '@/api/adminMerchant'
import { Location, OfficeBuilding, Phone, Refresh, Search, Shop, StarFilled } from '@element-plus/icons-vue'
import ConsolePageHeader from '@/components/common/ConsolePageHeader.vue'
import AsyncState from '@/components/common/AsyncState.vue'
import { useTableQuery } from '@/composables/useTableQuery'

const rowActionId = ref(null)
const rowActionType = ref('')

const {
    query,
    records: tableData,
    total,
    loading,
    loadError,
    loadData,
    handleSearch,
    handlePageChange
} = useTableQuery(getMerchantPage, {
    filters: { shopName: '', status: null },
    errorMessage: '查询请求失败',
    onError: (message) => ElMessage.error(message)
})

const isRowActionLoading = (id, type) => rowActionId.value === id && rowActionType.value === type

const handleAudit = async (id, status) => {
    if (rowActionId.value !== null) return
    const actionText = status === 1 ? '通过' : '驳回'
    try {
        let rejectReason = ''
        if (status === 3) {
            const result = await ElMessageBox.prompt(
                '请填写驳回理由，商家将根据这段说明修正资料后重新提交。',
                '驳回商家入驻申请',
                {
                    inputType: 'textarea',
                    inputPlaceholder: '例如：营业执照信息不清晰，请重新上传或填写有效证照编号',
                    customClass: 'admin-polish-dialog',
                    inputValue: '',
                    confirmButtonText: '确认驳回',
                    cancelButtonText: '取消',
                    inputValidator: value => {
                        const reason = value?.trim() || ''
                        if (!reason) return '请填写驳回理由'
                        if (reason.length > 500) return '驳回理由不能超过500个字符'
                        return true
                    }
                }
            )
            rejectReason = result.value.trim()
        } else {
            await ElMessageBox.confirm(`确认要${actionText}该商户的入驻申请吗？`, '审核确认', {
                type: 'success',
                customClass: 'admin-polish-dialog',
                confirmButtonText: '确定审核',
                cancelButtonText: '取消',
                confirmButtonClass: 'el-button--success'
            })
        }
        rowActionId.value = id
        rowActionType.value = status === 1 ? 'approve' : 'reject'
        const res = await auditMerchant({ id, status, ...(rejectReason ? { rejectReason } : {}) })
        if (res.code !== 200) throw new Error(res.message || '操作失败')
        ElMessage.success(res.message || `已${actionText}申请`)
        await loadData()
    } catch (error) {
        if (error !== 'cancel' && error !== 'close') ElMessage.error(error.message || '操作异常')
    } finally {
        rowActionId.value = null
        rowActionType.value = ''
    }
}

const handleUpdateStatus = async (id, status) => {
    if (rowActionId.value !== null) return
    const actionText = status === 2 ? '封停/禁用' : '解除封停'
    try {
        await ElMessageBox.confirm(`确定要 对该账号进行 [${actionText}] 操作吗？`, '账号管护警告', {
            type: 'warning',
            customClass: 'admin-polish-dialog',
            confirmButtonText: '确定执行',
            cancelButtonText: '取消',
            confirmButtonClass: status === 2 ? 'el-button--warning' : 'el-button--primary'
        })
        rowActionId.value = id
        rowActionType.value = status === 2 ? 'disable' : 'enable'
        const res = await updateMerchantStatus({ id, status })
        if (res.code !== 200) throw new Error(res.message || '状态更新失败')
        ElMessage.success(res.message || '状态已更新')
        await loadData()
    } catch (error) {
        if (error !== 'cancel' && error !== 'close') ElMessage.error(error.message || '请求异常')
    } finally {
        rowActionId.value = null
        rowActionType.value = ''
    }
}

const formatStatus = (status) => {
    if (status === 0) return '待审核'
    if (status === 1) return '正常'
    if (status === 2) return '已封禁'
    if (status === 3) return '已驳回'
    return '状态异常'
}

const statusTagType = (status) => {
    if (status === 0) return 'warning'
    if (status === 1) return 'success'
    if (status === 2) return 'danger'
    if (status === 3) return 'info'
    return ''
}

const formatRating = (rating) => {
    if (!rating || Number(rating) === 0) return '暂无评分'
    return Number(rating).toFixed(1)
}

</script>

<style scoped>
.merchant-manage-page {
    min-height: 100%;
}

.main-card {
    min-width: 0;
    border: 1px solid var(--border-default);
    border-radius: var(--radius-md);
    background: var(--surface-raised);
}

.toolbar {
    display: flex;
    justify-content: space-between;
    flex-wrap: wrap;
    gap: 16px;
    margin-bottom: 20px;
}

.filter-group, .action-group {
    display: flex;
    gap: 12px;
    align-items: center;
    flex-wrap: wrap;
}

.search-input { width: 260px; }
.status-select { width: 160px; }

.search-btn {
    font-weight: 500;
}

.refresh-btn {
    border-radius: 8px;
    font-weight: 500;
}

/* Data Table styling */
.data-table {
    border-radius: 8px;
    overflow: hidden;
    border: 1px solid var(--border-default);
}

:deep(.merchant-table-header) {
    height: 54px;
    border-bottom: 1px solid var(--border-default) !important;
    background: var(--surface-soft) !important;
    color: var(--text-secondary);
    font-weight: 600;
}

.id-text {
    font-family: var(--font-mono);
    font-size: 14px;
    color: var(--text-secondary);
    background: var(--surface-soft);
    padding: 2px 6px;
    border-radius: 4px;
}

.shop-info {
    display: flex;
    align-items: center;
    gap: 12px;
}

.shop-avatar {
    width: 44px;
    height: 44px;
    background: var(--surface-strong);
    color: var(--text-primary);
    border-radius: 10px;
    display: flex;
    align-items: center;
    justify-content: center;
    font-size: 18px;
    font-weight: 600;
    flex-shrink: 0;
}

.shop-details {
    display: flex;
    flex-direction: column;
    gap: 4px;
}

.shop-name {
    font-weight: 600;
    color: var(--text-primary);
    font-size: 15px;
}

.shop-address {
    font-size: 13px;
    color: var(--text-secondary);
    display: flex;
    align-items: center;
    gap: 4px;
}

.icon-map {
    font-size: 12px;
}

.phone-text {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    font-size: 14px;
    color: var(--text-secondary);
    font-weight: 500;
}

.rating-cell {
    display: inline-flex;
    align-items: center;
    gap: 4px;
    background: color-mix(in srgb, var(--warning) 14%, transparent);
    padding: 4px 10px;
    border-radius: 20px;
    border: 1px solid color-mix(in srgb, var(--warning) 32%, transparent);
}

.rating-icon {
    font-size: 12px;
}

.rating-score {
    color: var(--text-primary);
    font-weight: 700;
    font-size: 14px;
}

.no-rating {
    color: var(--text-secondary);
    font-size: 13px;
}

.status-tag {
    border: none;
    font-weight: 500;
    padding: 0 12px;
    border-radius: 20px;
    display: inline-flex;
    align-items: center;
    gap: 6px;
}

.status-dot {
    width: 6px;
    height: 6px;
    border-radius: 50%;
}

.dot-success { background-color: var(--success); }
.dot-warning { background-color: var(--warning); }
.dot-danger { background-color: var(--danger); }
.dot-info { background-color: var(--text-disabled); }

.time-text {
    color: var(--text-secondary);
    font-size: 13px;
}

.row-actions {
    display: flex;
    align-items: center;
    justify-content: center;
    gap: 8px;
}

.action-btn {
    border-radius: 6px;
}

.rejected-text {
    color: var(--text-secondary);
    font-size: 13px;
    font-style: italic;
}

.reject-reason-cell {
    display: block;
    overflow: hidden;
    color: var(--text-danger);
    font-size: 13px;
    line-height: 1.5;
    text-overflow: ellipsis;
    white-space: nowrap;
}

.muted-cell {
    color: var(--text-secondary);
}

.empty-state {
    padding: 50px 0;
    display: flex;
    flex-direction: column;
    align-items: center;
    color: var(--text-secondary);
}

.empty-icon {
    font-size: 48px;
    margin-bottom: 12px;
    opacity: 0.5;
}

.empty-text {
    font-size: 15px;
}

.pagination-container {
    margin-top: 24px;
    display: flex;
    justify-content: flex-end;
    align-items: center;
}

@media (max-width: 720px) {
    .toolbar,
    .filter-group,
    .action-group {
        align-items: stretch;
        flex-direction: column;
    }

    .search-input,
    .status-select,
    .filter-group .el-button,
    .action-group .el-button {
        width: 100%;
    }

    .pagination-container {
        justify-content: flex-start;
        overflow-x: auto;
    }
}
</style>
