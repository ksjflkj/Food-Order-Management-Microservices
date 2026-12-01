<template>
    <div class="console-page merchant-polish merchant-order-page">
        <ConsolePageHeader title="订单管理" description="按处理状态快速定位订单，并完成接单、出餐和退款审核" :icon="List">
            <template #actions>
                <el-button v-if="fulfillmentWorkbenchEnabled" @click="$router.push('/merchant/fulfillment-exceptions')">履约异常待跟进</el-button>
                <el-input 
                    v-model="searchQuery" 
                    placeholder="输入订单号、备注..." 
                    class="search-input"
                    aria-label="搜索订单号或备注"
                    clearable
                    @input="handleSearch"
                >
                    <template #prefix>
                        <el-icon><Search /></el-icon>
                    </template>
                </el-input>
            </template>
        </ConsolePageHeader>

        <!-- 订单分类 Tabs -->
        <el-card class="main-card" shadow="never" :body-style="{ padding: '0 24px' }">
            <el-tabs v-model="activeTab" class="order-tabs" @tab-change="handleTabChange">
                <el-tab-pane name="PAID">
                    <template #label>
                        <span>待接单</span>
                        <el-badge :value="paidCount" :max="99" class="tab-badge" v-if="paidCount > 0" />
                    </template>
                </el-tab-pane>
                <el-tab-pane name="ACCEPTED">
                    <template #label>
                        <span>出餐中</span>
                        <el-badge :value="acceptedCount" :max="99" type="warning" class="tab-badge" v-if="acceptedCount > 0" />
                    </template>
                </el-tab-pane>
                <el-tab-pane label="已出餐 / 待收货" name="READY_FOR_RECEIPT" />
                <el-tab-pane name="REFUND_REVIEW">
                    <template #label>
                        <span>退款审核</span>
                        <el-badge :value="refundPendingCount" :max="99" type="danger" class="tab-badge" v-if="refundPendingCount > 0" />
                    </template>
                </el-tab-pane>
                <el-tab-pane label="待支付" name="PENDING_PAYMENT" />


                <el-tab-pane label="已退款" name="REFUNDED" />
                <el-tab-pane label="已完成" name="COMPLETED" />
                <el-tab-pane label="已取消" name="CANCELLED" />
                <el-tab-pane name="ALL">
                    <template #label>
                        <span style="color: var(--text-secondary)">全部订单</span>
                    </template>
                </el-tab-pane>
            </el-tabs>

            <div class="list-container">
                <AsyncState
                    v-if="loading || loadError"
                    :loading="loading"
                    :error="loadError"
                    title="订单加载失败"
                    loading-text="订单加载中"
                    :rows="5"
                    @retry="loadData"
                />

                <el-empty v-else-if="orderList.length === 0" description="暂无符合条件的订单" :image-size="160" />

                <div v-else class="order-grid">
                    <el-card 
                        v-for="item in orderList" 
                        :key="item.id" 
                        class="order-card"
                        :class="{'is-urgent': item.status === 'PAID'}"
                        shadow="never"
                        :body-style="{ padding: '0' }"
                    >
                        <div class="card-header">
                            <div class="header-left">
                                <span class="order-time">{{ item.createTime }}</span>
                                <button type="button" class="order-no" :title="item.orderNo" :aria-label="`复制订单号${item.orderNo}`" @click="copyOrderNo(item.orderNo)">
                                    <el-icon aria-hidden="true"><Ticket /></el-icon><span>{{ item.orderNo }}</span>
                                </button>
                                <el-tag
                                    v-if="item.sourceType === 'SECKILL'"
                                    class="source-tag"
                                    type="danger"
                                    effect="light"
                                    size="small"
                                >秒杀订单</el-tag>
                            </div>
                            <div class="status-tags">
                                <el-tag :type="statusTagType(item.status)" effect="light" class="status-tag" round>
                                    {{ formatMerchantOrderStatus(item.status) }}
                                </el-tag>
                                <el-tag
                                    v-if="hasRefundState(item.refundStatus)"
                                    :type="refundStatusTagType(item.refundStatus)"
                                    effect="light"
                                    round
                                >{{ formatRefundStatus(item.refundStatus) }}</el-tag>
                            </div>
                        </div>

                        <div class="card-body">
                            <div class="user-info">
                                <div class="avatar-box"><el-icon><UserFilled /></el-icon></div>
                                <div class="info-texts">
                                    <div class="username">{{ item.username }}</div>
                                </div>
                                <div class="order-amount">
                                    <span class="symbol">¥</span>
                                    <span class="num">{{ item.totalAmount }}</span>
                                </div>
                            </div>
                            
                            <div class="remark-box" v-if="item.remark">
                                <el-icon class="remark-icon"><ChatDotSquare /></el-icon>
                                <span class="remark-text">{{ item.remark }}</span>
                            </div>
                        </div>

                        <div class="card-footer">
                            <el-button plain size="small" @click="goDetail(item.id)">
                                查看详情
                            </el-button>
                            
                            <div class="action-btn-group">
                                <el-button 
                                    v-if="item.canAccept" 
                                    type="primary"
                                    class="primary-action-btn"
                                    :loading="isActionLoading(item.id, 'accept')"
                                    :disabled="actionLoadingId !== null"
                                    @click="handleAccept(item.id)"
                                >
                                    <el-icon><Check /></el-icon>立即接单
                                </el-button>

                                <el-button 
                                    v-if="item.canMarkReady" 
                                    type="success" 
                                    class="primary-action-btn"
                                    :loading="isActionLoading(item.id, 'complete')"
                                    :disabled="actionLoadingId !== null"
                                    @click="handleComplete(item.id)"
                                >
                                    <el-icon><Select /></el-icon>完成出餐
                                </el-button>

                                <template v-if="item.canReviewRefund">
                                    <el-button
                                        type="success"
                                        size="small"
                                        class="primary-action-btn"
                                        :loading="isActionLoading(item.id, 'agree-refund')"
                                        :disabled="actionLoadingId !== null"
                                        @click="handleAgreeRefund(item)"
                                    >
                                        <el-icon><Check /></el-icon>同意退款
                                    </el-button>
                                    <el-button
                                        type="danger"
                                        plain
                                        size="small"
                                        :loading="isActionLoading(item.id, 'reject-refund')"
                                        :disabled="actionLoadingId !== null"
                                        @click="handleRejectRefund(item)"
                                    >
                                        <el-icon><Close /></el-icon>拒绝
                                    </el-button>
                                </template>
                            </div>
                        </div>
                    </el-card>
                </div>

                <div class="pagination-wrapper" v-if="!loading && !loadError && pageTotal > 0">
                    <el-pagination
                        v-model:current-page="query.current"
                        v-model:page-size="query.size"
                        :page-sizes="[12, 24, 48, 96]"
                        layout="total, sizes, prev, pager, next, jumper"
                        :total="pageTotal"
                        @size-change="onSizeChange"
                        @current-change="onCurrentChange"
                        background
                    />
                </div>
            </div>
        </el-card>
    </div>
</template>

<script setup>
import { fulfillmentWorkbenchEnabled } from '@/utils/fulfillmentCase'
import { onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { 
    List, Search, Ticket, UserFilled, ChatDotSquare, Check, Close, Select 
} from '@element-plus/icons-vue'
import AsyncState from '@/components/common/AsyncState.vue'
import ConsolePageHeader from '@/components/common/ConsolePageHeader.vue'
import { useTableQuery } from '@/composables/useTableQuery'
import {
    acceptMerchantOrder,
    completeMerchantOrder,
    getMerchantOrderList,
    agreeRefund,
    rejectRefund
} from '@/api/merchantOrder'
import { subscribeOrderRefresh } from '@/utils/orderNotificationRefresh'
import { formatMerchantOrderStatus, statusTagType } from '@/utils/orderStatusDisplay'
import { formatRefundStatus, hasRefundState, refundStatusTagType } from '@/utils/refundStatusDisplay'


const route = useRoute()
const router = useRouter()

const VALID_TABS = new Set([
    'PAID',
    'ACCEPTED',
    'READY_FOR_RECEIPT',
    'REFUND_REVIEW',
    'PENDING_PAYMENT',
    'REFUNDED',
    'COMPLETED',
    'CANCELLED',
    'ALL'
])

const parseTabFromQuery = (tabVal) => {
    const val = String(tabVal || '').trim()
    return VALID_TABS.has(val) ? val : null
}

// State
const initialTab = parseTabFromQuery(route?.query?.tab || route?.query?.fromTab) || 'PAID'
const activeTab = ref(initialTab)
const initialKw = String(route?.query?.kw || route?.query?.fromKw || '').trim()
const searchQuery = ref(initialKw)
const actionLoadingId = ref(null)
const actionLoadingType = ref('')
const paidCount = ref(0)
const acceptedCount = ref(0)
const refundPendingCount = ref(0)
let unsubscribeOrderRefresh = null
let searchTimer = null
let countsRequestId = 0

// Tab 和搜索框都不在 query 里（activeTab 要映射成 status / refundStatus 两种字段），
// 所以用 params 在发请求前拼出后端真正需要的参数。
const buildOrderQuery = (snapshot) => {
    const params = {
        current: snapshot.current,
        size: snapshot.size
    }
    if (activeTab.value === 'REFUND_REVIEW') {
        params.refundStatus = 'PENDING'
    } else if (activeTab.value === 'REFUNDED') {
        params.refundStatus = 'REFUNDED'
    } else if (activeTab.value !== 'ALL') {
        params.status = activeTab.value
    }

    const keyword = searchQuery.value.trim()
    if (keyword) {
        params.keyword = keyword
    }
    return params
}

const {
    query,
    records: orderList,
    total: pageTotal,
    loading,
    loadError,
    loadData,
    handleSearch: handleTableSearch,
    handleSizeChange,
    handlePageChange: handleCurrentChange
} = useTableQuery(getMerchantOrderList, {
    size: 12,
    // 首屏要和 Tab 角标一起发起，见下面的 refreshAll
    immediate: false,
    errorMessage: '订单加载失败，请稍后重试',
    params: buildOrderQuery
})

const initialPage = Number(route?.query?.page || route?.query?.fromPage)
if (Number.isInteger(initialPage) && initialPage > 1) {
    query.current = initialPage
}

const syncRouteQuery = () => {
    if (typeof router?.replace !== 'function') return
    const nextQuery = { ...(route?.query || {}) }
    delete nextQuery.fromTab
    delete nextQuery.fromPage
    delete nextQuery.fromKw

    if (activeTab.value && activeTab.value !== 'PAID') {
        nextQuery.tab = activeTab.value
    } else {
        delete nextQuery.tab
    }

    if (query.current > 1) {
        nextQuery.page = String(query.current)
    } else {
        delete nextQuery.page
    }

    const keyword = searchQuery.value.trim()
    if (keyword) {
        nextQuery.kw = keyword
    } else {
        delete nextQuery.kw
    }

    const currentQuery = route?.query || {}
    const hasDiff = Object.keys(nextQuery).length !== Object.keys(currentQuery).length ||
        Object.keys(nextQuery).some(k => nextQuery[k] !== currentQuery[k])
    if (hasDiff) {
        router.replace({ query: nextQuery }).catch(() => {})
    }
}

const handleTabChange = (tabName) => {
    const targetTab = parseTabFromQuery(tabName)
    if (targetTab) {
        activeTab.value = targetTab
    }
    syncRouteQuery()
    handleTableSearch()
}

const onCurrentChange = (val) => {
    handleCurrentChange(val)
    syncRouteQuery()
}

const onSizeChange = (val) => {
    handleSizeChange(val)
    syncRouteQuery()
}

watch(
    () => route?.query?.tab,
    (newTab) => {
        const targetTab = parseTabFromQuery(newTab) || 'PAID'
        if (targetTab !== activeTab.value) {
            activeTab.value = targetTab
            handleTableSearch()
        }
    }
)

// 首屏、订单操作成功、SSE 推送与定时校准都更新角标；切 Tab、搜索、翻页只查列表。
// 角标失败不影响列表，沿用上次数字；并发刷新时只有最新请求能回写。
const loadTabCounts = async () => {
    const requestId = ++countsRequestId
    try {
        const [paidRes, acceptedRes, refundRes] = await Promise.all([
            getMerchantOrderList({ current: 1, size: 1, status: 'PAID' }),
            getMerchantOrderList({ current: 1, size: 1, status: 'ACCEPTED' }),
            getMerchantOrderList({ current: 1, size: 1, refundStatus: 'PENDING' })
        ])
        if (requestId !== countsRequestId) return
        paidCount.value = Number(paidRes.data?.total || 0)
        acceptedCount.value = Number(acceptedRes.data?.total || 0)
        refundPendingCount.value = Number(refundRes.data?.total || 0)
    } catch {
        // 角标是辅助信息，失败就沿用上一次的数字
    }
}

const refreshAll = (showLoading) => Promise.all([loadData(showLoading), loadTabCounts()])

const handleSearch = () => {
    query.current = 1
    clearTimeout(searchTimer)
    // 输入搜索走静默加载，否则每敲一个字都要闪一次骨架屏
    searchTimer = setTimeout(() => {
        syncRouteQuery()
        loadData(false)
    }, 300)
}

const isActionLoading = (id, type) => actionLoadingId.value === id && actionLoadingType.value === type

const startAction = (id, type) => {
    actionLoadingId.value = id
    actionLoadingType.value = type
}

const finishAction = () => {
    actionLoadingId.value = null
    actionLoadingType.value = ''
}

const goDetail = (id) => {
    router.push({
        path: `/merchant/orders/${id}`,
        query: {
            fromTab: activeTab.value,
            ...(query.current > 1 ? { fromPage: query.current } : {}),
            ...(searchQuery.value.trim() ? { fromKw: searchQuery.value.trim() } : {})
        }
    })
}

const copyOrderNo = (no) => {
    navigator.clipboard.writeText(no).then(() => {
        ElMessage.success('订单号已复制')
    }).catch(() => {
        ElMessage.error('复制失败，请手动选择')
    })
}

const handleAccept = async (id) => {
    if (actionLoadingId.value !== null) return
    startAction(id, 'accept')
    try {
        await acceptMerchantOrder(id)
        ElMessage.success('接单成功')
        await refreshAll(false)
    } catch (error) {
        ElMessage.error(error.message || '接单失败')
    } finally {
        finishAction()
    }
}

const handleComplete = async (id) => {
    if (actionLoadingId.value !== null) return
    startAction(id, 'complete')
    try {
        await completeMerchantOrder(id)
        ElMessage.success('已完成出餐，等待用户确认收货')
        await refreshAll(false)
    } catch (error) {
        ElMessage.error(error.message || '完成订单失败')
    } finally {
        finishAction()
    }
}

const handleAgreeRefund = async (item) => {
    try {
        await ElMessageBox.confirm(
            `${item.resourceCompensationDescription || '退款到账后将按订单阶段处理关联资源'}，操作不可撤销。`,
            '同意退款确认',
            { type: 'warning', confirmButtonText: '确认同意', cancelButtonText: '再想想' }
        )
        if (actionLoadingId.value !== null) return
        startAction(item.id, 'agree-refund')
        const res = await agreeRefund(item.id)
        ElMessage.success(res.message || '已同意退款')
        await refreshAll(false)
    } catch (error) {
        if (error !== 'cancel') ElMessage.error(error.message || '操作失败')
    } finally {
        finishAction()
    }
}

const handleRejectRefund = async (item) => {
    try {
        const { value: rejectReason } = await ElMessageBox.prompt(
            '请输入拒绝退款的理由，用户将看到此说明。',
            '拒绝退款',
            {
                confirmButtonText: '确认拒绝',
                cancelButtonText: '取消',
                inputPlaceholder: '例如：商品已制作完成，不支持退款',
                inputType: 'textarea',
                inputValidator: value => Boolean(value && value.trim()) || '拒绝原因不能为空',
            }
        )
        if (actionLoadingId.value !== null) return
        startAction(item.id, 'reject-refund')
        const res = await rejectRefund(item.id, { rejectReason: rejectReason.trim() })
        ElMessage.success(res.message || '已拒绝退款申请')
        await refreshAll(false)
    } catch (error) {
        if (error !== 'cancel') ElMessage.error(error.message || '操作失败')
    } finally {
        finishAction()
    }
}

onMounted(() => {
    refreshAll()
    unsubscribeOrderRefresh = subscribeOrderRefresh(() => refreshAll(false))
})

onUnmounted(() => {
    countsRequestId++
    clearTimeout(searchTimer)
    if (unsubscribeOrderRefresh) unsubscribeOrderRefresh()
})
</script>

<style scoped>
.search-input {
    width: 320px;
}

.main-card {
    border: 1px solid var(--border-default);
    border-radius: var(--radius-md);
    background: var(--surface-raised);
}

.status-tags {
    display: flex;
    flex-wrap: wrap;
    justify-content: flex-end;
    gap: 8px;
}

.order-tabs :deep(.el-tabs__nav-wrap::after) {
    height: 1px;
    background-color: var(--border-subtle);
}

.order-tabs :deep(.el-tabs__item) {
    font-size: 14px;
    height: 52px;
    line-height: 52px;
}

.tab-badge {
    margin-left: 4px;
    margin-top: -2px;
}

.list-container {
    padding: 20px 0;
}

.order-grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
    gap: var(--space-4);
}

.order-card {
    border: 1px solid var(--border-default);
    border-radius: var(--radius-md);
    background: var(--surface-raised);
    transition: border-color var(--duration-fast) var(--ease-out),
        background-color var(--duration-fast) var(--ease-out);
}

.order-card:hover {
    border-color: var(--border-strong);
}

.order-card.is-urgent {
    border-color: var(--status-danger-border);
}

.card-header {
    display: flex;
    justify-content: space-between;
    align-items: center;
    padding: 16px 20px;
    border-bottom: 1px solid var(--border-subtle);
    background: var(--surface-soft);
}

.order-card.is-urgent .card-header {
    background: var(--status-danger-soft);
    border-bottom-color: var(--status-danger-border);
}

.header-left {
    display: flex;
    flex-direction: column;
    gap: 4px;
}

.source-tag {
    align-self: flex-start;
}

.order-time {
    font-size: 13px;
    color: var(--text-secondary);
}

.order-no {
    min-height: 44px;
    min-width: 0;
    padding: 0;
    border: 0;
    background: transparent;
    text-align: left;
    overflow-wrap: anywhere;
    font-size: 13px;
    color: var(--text-secondary);
    font-family: var(--font-mono);
    cursor: pointer;
    display: flex;
    align-items: center;
    gap: 4px;
}

.order-no:hover {
    color: var(--text-brand);
}

.card-body {
    padding: 20px;
}

.user-info {
    display: flex;
    align-items: center;
    margin-bottom: 16px;
}

.avatar-box {
    width: 40px;
    height: 40px;
    background: var(--status-info-soft);
    border-radius: 50%;
    display: flex;
    align-items: center;
    justify-content: center;
    font-size: 20px;
    color: var(--info);
    margin-right: 12px;
}

.info-texts {
    flex: 1;
    min-width: 0;
}

.username {
    font-size: 16px;
    font-weight: 600;
    color: var(--text-primary);
}

.order-amount {
    color: var(--text-brand);
    overflow-wrap: anywhere;
}

.symbol {
    font-size: 14px;
    margin-right: 2px;
}

.num {
    font-size: 24px;
    font-weight: 700;
}

.remark-box {
    background: var(--status-warning-soft);
    border-radius: var(--radius-sm);
    padding: 10px 14px;
    display: flex;
    align-items: flex-start;
    gap: 8px;
    color: var(--text-brand);
}

.remark-icon {
    font-size: 16px;
    margin-top: 2px;
}

.remark-text {
    font-size: 13px;
    line-height: 1.5;
}

.card-footer {
    padding: 12px 20px;
    display: flex;
    justify-content: space-between;
    align-items: center;
    border-top: 1px solid var(--border-subtle);
}

.primary-action-btn {
    padding: 8px 24px;
    font-weight: 600;
}

.merchant-polish .primary-action-btn:not(:disabled) { background: var(--action-primary-bg); border-color: var(--action-primary-bg); color: var(--action-primary-text); }

.pagination-wrapper {
    display: flex;
    justify-content: center;
    margin-top: 30px;
}

@media (max-width: 720px) {
    .search-input {
        width: min(100%, 360px);
    }

    .main-card :deep(.el-card__body) {
        padding: 0 var(--space-2) !important;
    }

    .order-tabs {
        overflow-x: auto;
    }

    .order-tabs :deep(.el-tabs__nav-wrap) {
        min-width: 620px;
    }

    .order-grid {
        grid-template-columns: 1fr;
    }

    .card-header,
    .card-footer {
        align-items: flex-start;
        gap: var(--space-3);
        flex-direction: column;
    }

    .action-btn-group {
        width: 100%;
        display: flex;
        flex-wrap: wrap;
    }

    .card-header, .card-body, .card-footer { padding: 12px; }
    .user-info { gap: 8px; flex-wrap: wrap; }
    .avatar-box { margin-right: 0; flex: 0 0 36px; }
    .card-footer > .el-button, .action-btn-group .el-button { width: 100%; }

    .pagination-wrapper {
        justify-content: flex-start;
        overflow-x: auto;
    }
}
</style>
