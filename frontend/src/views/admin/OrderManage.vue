<template>
    <div class="console-page admin-polish admin-order-page">
        <ConsolePageHeader title="平台订单管理" description="全局查询并监管平台交易订单状态" :icon="List"><template #actions><el-button v-if="fulfillmentWorkbenchEnabled" @click="$router.push('/admin/fulfillment-exceptions')">履约异常待跟进</el-button></template></ConsolePageHeader>

        <el-card class="main-card" shadow="never">
            <!-- 搜索与工具栏 -->
            <div class="toolbar">
                <div class="filter-group">
                    <el-input v-model="query.orderNo" placeholder="搜索订单编号..." aria-label="搜索订单编号" clearable class="filter-item search-input" @keyup.enter="handleSearch">
                        <template #prefix>
                            <el-icon><Search /></el-icon>
                        </template>
                    </el-input>
                    
                    <el-select v-model="query.status" placeholder="履约状态" aria-label="筛选履约状态" clearable class="filter-item status-select" @change="handleSearch">
                        <el-option label="待支付" value="PENDING_PAYMENT" />
                        <el-option label="已支付" value="PAID" />
                        <el-option label="商家已接单" value="ACCEPTED" />
                        <el-option label="已出餐 / 待收货" value="READY_FOR_RECEIPT" />
                        <el-option label="订单已完成" value="COMPLETED" />
                        <el-option label="已退款" value="REFUNDED" />
                        <el-option label="取消交易" value="CANCELLED" />
                    </el-select>
                    <el-select v-model="query.refundStatus" placeholder="退款状态" aria-label="筛选退款状态" clearable class="filter-item status-select" @change="handleSearch">
                        <el-option label="无退款" value="NONE" />
                        <el-option label="等待商家审核" value="PENDING" />
                        <el-option label="退款被拒绝" value="REJECTED" />
                        <el-option label="平台仲裁中" value="ARBITRATING" />
                        <el-option label="退款处理中" value="PROCESSING" />
                        <el-option label="退款已到账" value="REFUNDED" />
                    </el-select>
                    
                    <el-button class="search-btn" :loading="loading" :disabled="loading" @click="handleSearch">
                        <el-icon><Search /></el-icon>检索订单
                    </el-button>
                </div>

                <div class="action-group">
                    <el-button :loading="loading" :disabled="loading" @click="handleSearch" class="refresh-btn" plain>
                        <el-icon><Refresh /></el-icon>刷新数据
                    </el-button>
                </div>
            </div>

            <p class="table-scroll-hint">表格可左右滑动查看完整信息与操作</p>
            <AsyncState
                v-if="loading || loadError"
                :loading="loading"
                :error="loadError"
                title="平台订单加载失败"
                loading-text="平台订单加载中"
                :rows="5"
                @retry="loadData"
            />

            <!-- 数据表格 -->
            <el-table v-else :data="orderList" class="data-table"
                      header-cell-class-name="order-table-header"
                      :row-style="{ height: '68px' }">
                
                <el-table-column label="订单编号" min-width="240">
                    <template #default="{ row }">
                        <div class="order-no-cell">
                            <el-icon class="icon-receipt"><Tickets /></el-icon>
                            <span class="order-no-text">{{ row.orderNo }}</span>
                            <el-tag
                                v-if="row.sourceType === 'SECKILL'"
                                type="danger"
                                effect="light"
                                size="small"
                            >秒杀订单</el-tag>
                        </div>
                    </template>
                </el-table-column>
                
                <el-table-column label="交易双方" min-width="220">
                    <template #default="{ row }">
                        <div class="parties-cell">
                            <div class="party-item user-party">
                                <span class="party-label">买</span>
                                <span class="party-name">{{ row.username || '未知用户' }}</span>
                            </div>
                            <div class="party-divider">⇌</div>
                            <div class="party-item shop-party">
                                <span class="party-label">卖</span>
                                <span class="party-name">{{ row.shopName || '未知商家' }}</span>
                            </div>
                        </div>
                    </template>
                </el-table-column>
                
                <el-table-column prop="totalAmount" label="订单金额" width="140" align="right">
                    <template #default="{ row }">
                        <div class="amount-cell">
                            <span class="amount-symbol">¥</span>
                            <span class="amount-value">{{ row.totalAmount }}</span>
                        </div>
                    </template>
                </el-table-column>
                
                <el-table-column label="履约状态" width="160" align="center">
                    <template #default="{ row }">
                        <el-tag :type="statusTagType(row.status)" effect="light" class="status-tag" round>
                            <span class="status-dot" :class="'dot-' + statusTagType(row.status)"></span>
                            {{ formatStatus(row.status) }}
                        </el-tag>
                    </template>
                </el-table-column>
                <el-table-column label="退款状态" width="150" align="center">
                    <template #default="{ row }">
                        <el-tag
                            v-if="hasRefundState(row.refundStatus)"
                            :type="refundStatusTagType(row.refundStatus)"
                            effect="light"
                            round
                        >{{ formatRefundStatus(row.refundStatus) }}</el-tag>
                        <span v-else class="empty-remark">无退款</span>
                    </template>
                </el-table-column>
                
                <el-table-column label="备注说明" min-width="160" show-overflow-tooltip>
                    <template #default="{ row }">
                        <span class="remark-text" :class="{'empty-remark': !row.remark}">{{ row.remark || '无备注' }}</span>
                    </template>
                </el-table-column>
                
                <el-table-column prop="createTime" label="下单时间" width="180" align="center">
                    <template #default="{ row }">
                        <span class="time-text">{{ row.createTime }}</span>
                    </template>
                </el-table-column>
                
                <el-table-column label="平台管理" width="140" align="center" fixed="right">
                    <template #default="{ row }">
                        <el-button link type="primary" class="action-btn" @click="goDetail(row.id)">
                            查看详情<el-icon class="arrow-icon"><ArrowRight /></el-icon>
                        </el-button>
                    </template>
                </el-table-column>
                
                <template #empty>
                    <div class="empty-state">
                        <el-icon class="empty-icon"><FolderOpened /></el-icon>
                        <p class="empty-text">后台暂无查询到匹配的订单数据</p>
                    </div>
                </template>
            </el-table>

            <div class="pagination-container" v-if="!loading && !loadError && (total > 0 || orderList.length > 0)">
                <el-pagination 
                    v-model:current-page="query.current"
                    v-model:page-size="query.size"
                    :page-sizes="[10, 20, 50]"
                    background 
                    layout="total, sizes, prev, pager, next, jumper" 
                    :total="total" 
                    @size-change="handleSizeChange"
                    @current-change="handlePageChange" />
            </div>
        </el-card>
    </div>
</template>

<script setup>
import { fulfillmentWorkbenchEnabled } from '@/utils/fulfillmentCase'
import { onMounted, onUnmounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { getAdminOrderList } from '@/api/adminOrder'
import { useTableQuery } from '@/composables/useTableQuery'
import { subscribeOrderRefresh } from '@/utils/orderNotificationRefresh'
import { ArrowRight, FolderOpened, List, Refresh, Search, Tickets } from '@element-plus/icons-vue'
import AsyncState from '@/components/common/AsyncState.vue'
import ConsolePageHeader from '@/components/common/ConsolePageHeader.vue'
import { formatStatus, statusTagType } from '@/utils/orderStatusDisplay'
import { formatRefundStatus, hasRefundState, refundStatusTagType } from '@/utils/refundStatusDisplay'

const router = useRouter()
const route = useRoute()
const positiveInteger = (value, fallback) => {
    const number = Number(value)
    return Number.isInteger(number) && number > 0 ? number : fallback
}
let unsubscribeOrderRefresh = null

const {
    query,
    records: orderList,
    total,
    loading,
    loadError,
    loadData,
    handleSearch,
    handleSizeChange,
    handlePageChange
} = useTableQuery(getAdminOrderList, {
    filters: {
        orderNo: String(route.query.orderNo || ''),
        status: String(route.query.status || ''),
        refundStatus: String(route.query.refundStatus || ''),
        current: positiveInteger(route.query.current, 1),
        size: positiveInteger(route.query.size, 10)
    },
    errorMessage: '平台订单加载失败，请稍后重试',
    // 空字符串要转成 null 再发出去，后端把 '' 当成"筛选空状态"
    params: (snapshot) => ({
        ...snapshot,
        status: snapshot.status || null,
        refundStatus: snapshot.refundStatus || null
    }),
    // SSE 静默刷新失败时列表还有内容，就只弹提示，别把整块错误面板顶上来
    onError: (message, error, { usedErrorPanel }) => {
        if (!usedErrorPanel) ElMessage.error(error.message || '平台订单刷新失败')
    }
})

const goDetail = (id) => {
    router.push({ path: `/admin/orders/${id}`, query: {
        from: 'orders', orderNo: query.orderNo, status: query.status || '',
        refundStatus: query.refundStatus || '', current: String(query.current), size: String(query.size)
    } })
}

onMounted(() => {
    unsubscribeOrderRefresh = subscribeOrderRefresh(() => loadData(false))
})

onUnmounted(() => {
    if (unsubscribeOrderRefresh) unsubscribeOrderRefresh()
})
</script>

<style scoped>
.admin-order-page {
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

.search-input { width: 280px; }
.status-select { width: 180px; }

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

:deep(.order-table-header) {
    height: 54px;
    border-bottom: 1px solid var(--border-default) !important;
    background: var(--surface-soft) !important;
    color: var(--text-secondary);
    font-weight: 600;
}

.order-no-cell {
    display: flex;
    align-items: center;
    gap: 8px;
}

.icon-receipt {
    font-size: 16px;
    color: var(--text-secondary);
}

.order-no-text {
    font-family: var(--font-mono);
    font-size: 14px;
    color: var(--text-secondary);
    background: var(--surface-soft);
    padding: 4px 10px;
    border-radius: 6px;
    letter-spacing: 0;
}

.parties-cell {
    display: flex;
    align-items: center;
    gap: 12px;
    background: var(--surface-soft);
    padding: 6px 12px;
    border-radius: 8px;
    border: 1px solid var(--border-default);
}

.party-item {
    display: flex;
    align-items: center;
    gap: 6px;
}

.party-label {
    font-size: 11px;
    font-weight: 600;
    padding: 2px 6px;
    border-radius: 4px;
    display: inline-flex;
    align-items: center;
    justify-content: center;
}

.user-party .party-label { background: var(--status-info-soft); color: var(--text-primary); }
.shop-party .party-label { background: var(--status-warning-soft); color: var(--text-brand); }

.party-name {
    font-size: 13px;
    font-weight: 500;
    color: var(--text-primary);
    max-width: 90px;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
}

.party-divider {
    color: var(--text-secondary);
    font-size: 14px;
    font-weight: bold;
}

.amount-cell {
    display: inline-flex;
    align-items: baseline;
    gap: 2px;
}

.amount-symbol {
    font-size: 13px;
    color: var(--text-brand);
}

.amount-value {
    color: var(--text-brand);
    font-weight: 700;
    font-size: 16px;
}

.status-tag {
    border: none;
    font-weight: 600;
    padding: 0 14px;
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

.dot-primary { background-color: var(--brand-500); }
.dot-success { background-color: var(--success); }
.dot-warning { background-color: var(--warning); }
.dot-danger { background-color: var(--danger); }
.dot-info { background-color: var(--text-disabled); }

.remark-text {
    font-size: 13px;
    color: var(--text-secondary);
}

.empty-remark {
    color: var(--text-secondary);
    font-style: italic;
}

.time-text {
    color: var(--text-secondary);
    font-size: 13px;
}

.action-btn {
    font-weight: 600;
    font-size: 13px;
}

.arrow-icon {
    font-size: 14px;
    margin-left: 2px;
    transition: transform var(--duration-fast) var(--ease-out);
}

.action-btn:hover .arrow-icon {
    transform: translateX(4px);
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
