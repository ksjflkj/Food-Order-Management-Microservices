<template>
  <div class="console-page admin-polish admin-order-detail">
    <!-- 顶部导航与状态头 -->
    <ConsolePageHeader
      title="订单详情"
      :description="detail.orderNo ? `订单号：${detail.orderNo}` : loading ? '正在加载订单信息' : '未获取到订单信息'"
      :icon="Document"
    >
      <template #status>
        <div class="header-status" v-if="detail.status">
          <el-tag
            v-if="detail.sourceType === 'SECKILL'"
            class="source-tag"
            type="danger"
            effect="light"
            size="small"
            round
          >秒杀订单</el-tag>
          <el-tag :type="statusTagType(detail.status)" effect="light" round>
            {{ formatStatus(detail.status) }}
          </el-tag>
          <el-tag
            v-if="hasRefundState(detail.refundStatus)"
            :type="refundStatusTagType(detail.refundStatus)"
            effect="light"
            round
          >{{ formatRefundStatus(detail.refundStatus, detail.totalAmount) }}</el-tag>
        </div>
      </template>

      <template #actions>
        <div class="header-actions">
          <el-button class="back-btn" @click="goBack" plain round :icon="ArrowLeft">
            返回列表
          </el-button>

          <!-- 平台仲裁裁决按钮 -->
          <template v-if="detail.canArbitrate">
            <el-button
              type="success"
              round
              class="arbitrate-btn"
              :loading="actionLoadingType === 'approve'"
              :disabled="Boolean(actionLoadingType)"
              @click="handleArbitration(true)"
            >
              <el-icon><Check /></el-icon>支持退款
            </el-button>
            <el-button
              type="danger"
              plain
              round
              :loading="actionLoadingType === 'reject'"
              :disabled="Boolean(actionLoadingType)"
              @click="handleArbitration(false)"
            >
              <el-icon><Close /></el-icon>驳回申诉
            </el-button>
          </template>
        </div>
      </template>
    </ConsolePageHeader>

    <AsyncState
      v-if="loading || loadError"
      :loading="loading"
      :error="loadError"
      title="订单详情加载失败"
      loading-text="订单详情加载中"
      :rows="5"
      @retry="loadData"
    />

    <template v-else-if="detail.id">
      <OrderFulfillmentPanel :order="detail" role="ADMIN" @changed="loadData(false)" />
      <AfterSalePanel :order="detail" role="ADMIN" :focus-after-sale-id="route.query.afterSaleId" @changed="loadData(false)" />
      <!-- 1. 平台核心指标栏 (扁平轻量 4 列 KPI) -->
      <div class="kpi-grid">
        <div class="kpi-card tone-brand">
          <div class="kpi-icon-box"><el-icon><Money /></el-icon></div>
          <div class="kpi-content">
            <span class="kpi-label">订单金额</span>
            <span class="kpi-value font-display">
              <small>¥</small>{{ detail.totalAmount || '0.00' }}
            </span>
            <span class="kpi-hint">{{ paymentDescription }}</span>
          </div>
        </div>

        <div class="kpi-card tone-user">
          <div class="kpi-icon-box"><el-icon><User /></el-icon></div>
          <div class="kpi-content">
            <span class="kpi-label">下单买家</span>
            <span class="kpi-value font-text" :title="detail.username">
              {{ detail.username || '匿名买家' }}
            </span>
            <span class="kpi-hint">{{ detail.contactName || '未留联系人' }} · {{ detail.contactPhone || '未留电话' }}</span>
          </div>
        </div>

        <div class="kpi-card tone-shop">
          <div class="kpi-icon-box"><el-icon><Shop /></el-icon></div>
          <div class="kpi-content">
            <span class="kpi-label">履约商铺</span>
            <span class="kpi-value font-text" :title="detail.shopName || detail.merchantName">
              {{ detail.shopName || detail.merchantName || '商户 ID: ' + (detail.merchantId || '-') }}
            </span>
            <span class="kpi-hint">商户服务与履约监管</span>
          </div>
        </div>

        <div class="kpi-card tone-time">
          <div class="kpi-icon-box"><el-icon><Timer /></el-icon></div>
          <div class="kpi-content">
            <span class="kpi-label">交易流转状态</span>
            <span class="kpi-value font-text status-highlight" :class="`is-${detail.status?.toLowerCase()}`">
              {{ formatStatus(detail.status) }}
            </span>
            <span class="kpi-hint">{{ detail.createTime || '-' }}</span>
          </div>
        </div>
      </div>

      <!-- 2. 争议与售后仲裁面板（如出现退款或纠纷高优先级置顶展示） -->
      <div v-if="hasRefundState(detail.refundStatus) || detail.refundReason || detail.canArbitrate" class="arbitration-panel">
        <div class="arbitration-header">
          <div class="arbitration-title-group">
            <span class="arbitration-icon-box"><el-icon><WarningFilled /></el-icon></span>
            <div class="arbitration-title">
              <h3>{{ detail.refundMode === 'AFTER_SALES' ? '售后争议仲裁' : '退款争议处理' }}</h3>
              <small v-if="detail.canArbitrate">该订单已进入平台介入仲裁阶段，请核实买卖双方诉求后作出最终裁决</small>
              <small v-else>退款状态记录与历史处置说明</small>
            </div>
          </div>
          <el-tag :type="refundStatusTagType(detail.refundStatus)" effect="light" round>
            {{ formatRefundStatus(detail.refundStatus, detail.totalAmount) }}
          </el-tag>
        </div>

        <div class="arbitration-grid">
          <div class="dispute-statement-box user-side">
            <div class="statement-tag"><el-icon><User /></el-icon>买方诉求</div>
            <div class="statement-body">
              <div class="statement-row">
                <span class="label">申请原因：</span>
                <span class="value font-semibold">{{ detail.refundReason || '未填写具体原因' }}</span>
              </div>
              <div class="statement-row" v-if="detail.refundTime">
                <span class="label">申请时间：</span>
                <span class="value">{{ formatDateTime(detail.refundTime) }}</span>
              </div>
              <div class="statement-row" v-if="detail.refundOriginStatus">
                <span class="label">发起阶段：</span>
                <span class="value">{{ formatStatus(detail.refundOriginStatus) }}</span>
              </div>
            </div>
          </div>

          <div class="dispute-statement-box merchant-side">
            <div class="statement-tag"><el-icon><Shop /></el-icon>商家答辩 / 处置记录</div>
            <div class="statement-body">
              <div class="statement-row" v-if="detail.refundRejectReason">
                <span class="label">驳回理由：</span>
                <span class="value reject-value">{{ detail.refundRejectReason }}</span>
              </div>
              <div class="statement-row" v-else>
                <span class="label">商家状态：</span>
                <span class="value">{{ ['SUCCESS', 'REFUNDED'].includes(detail.refundStatus) ? formatRefundStatus('REFUNDED', detail.totalAmount) : '商家未驳回或退款处理中' }}</span>
              </div>
              <div class="statement-row" v-if="detail.resourceCompensationDescription">
                <span class="label">处置规则：</span>
                <span class="value">{{ isZeroAmountRefund(detail.refundStatus, detail.totalAmount) ? refundStatusHint(detail.refundStatus, detail.totalAmount) : detail.resourceCompensationDescription }}</span>
              </div>
            </div>
          </div>
        </div>

        <!-- 平台仲裁操作栏 -->
        <div v-if="detail.canArbitrate" class="arbitration-action-bar">
          <div class="action-hint">
            <strong>裁决操作：</strong>支持退款将立即触发原路退款结算；驳回申诉将终结该争议维权。
          </div>
          <div class="action-buttons">
            <el-button
              type="success"
              round
              :loading="actionLoadingType === 'approve'"
              :disabled="Boolean(actionLoadingType)"
              @click="handleArbitration(true)"
            >
              <el-icon><Check /></el-icon>支持用户退款
            </el-button>
            <el-button
              type="danger"
              plain
              round
              :loading="actionLoadingType === 'reject'"
              :disabled="Boolean(actionLoadingType)"
              @click="handleArbitration(false)"
            >
              <el-icon><Close /></el-icon>驳回申诉
            </el-button>
          </div>
        </div>
      </div>

      <!-- 3. 主体 2:1 双栏布局 -->
      <div class="order-main-layout">
        <!-- 左侧：商品明细与资金结算 (约 62%) -->
        <div class="layout-left">
          <div class="panel-card dishes-card">
            <div class="panel-header">
              <div class="header-title-group">
                <span class="panel-icon-box"><el-icon><Goods /></el-icon></span>
                <h3>商品明细与交易明细</h3>
              </div>
              <span class="count-pill">共计 {{ totalQuantity }} 件商品</span>
            </div>

            <div class="dishes-table-wrap">
              <p class="table-scroll-hint">表格可左右滑动查看完整交易明细</p>
              <el-table
                :data="detail.items || []"
                style="width: 100%"
                class="admin-dishes-table"
                header-cell-class-name="table-header-cell"
                :row-style="{ height: '62px' }"
              >
                <el-table-column label="商品名称 / 规格" min-width="200">
                  <template #default="{ row }">
                    <div class="item-cell">
                      <div class="item-avatar">{{ row.dishName ? row.dishName.charAt(0) : '餐' }}</div>
                      <div class="item-info">
                        <div class="item-name">{{ row.dishName }}</div>
                        <div v-if="row.dishTags" class="item-tags">
                          <span class="spec-badge">{{ row.dishTags }}</span>
                        </div>
                      </div>
                    </div>
                  </template>
                </el-table-column>

                <el-table-column prop="price" label="成交单价" width="120" align="right">
                  <template #default="{ row }"><span class="price-val">¥{{ row.price }}</span></template>
                </el-table-column>

                <el-table-column prop="quantity" label="数量" width="90" align="center">
                  <template #default="{ row }"><span class="qty-val">× {{ row.quantity }}</span></template>
                </el-table-column>

                <el-table-column prop="amount" label="本项小计" width="130" align="right">
                  <template #default="{ row }"><span class="amount-val">¥{{ row.amount }}</span></template>
                </el-table-column>

                <template #empty><el-empty description="暂无商品明细" :image-size="64" /></template>
              </el-table>
            </div>

            <!-- 结算与费用汇总 -->
            <div class="settlement-summary">
              <el-alert v-if="detail.pricingVersion === 2 && detail.pricingFinalized === false" title="订单未完成费用确认，不能支付" type="warning" :closable="false" />
              <OrderChargeSummary v-if="detail.charges" :charges="detail.charges" />
              <el-alert v-else-if="detail.pricingVersion === 2" title="订单费用明细暂不可用，请稍后重试" type="warning" :closable="false" />
              <template v-else>
              <div class="summary-row" v-if="detail.originalAmount && Number(detail.originalAmount) > Number(detail.totalAmount)">
                <span class="label">商品原价：</span>
                <span class="value">¥{{ detail.originalAmount }}</span>
              </div>
              <div class="summary-row" v-if="detail.discountAmount && Number(detail.discountAmount) > 0">
                <span class="label">活动优惠减免：</span>
                <span class="value discount-value">-¥{{ detail.discountAmount }}</span>
              </div>
              <div class="summary-row total-row">
                <span class="label">订单实付金额：</span>
                <span class="value total-amount">
                  <small>¥</small>{{ detail.totalAmount || '0.00' }}
                </span>
              </div>
              </template>
            </div>
          </div>
        </div>

        <!-- 右侧：双边履约卡片 + 交易时间线 (约 38%) -->
        <div class="layout-right">
          <!-- 1. 买家履约档案 -->
          <div class="panel-card user-card">
            <div class="panel-header">
              <div class="header-title-group">
                <span class="panel-icon-box"><el-icon><User /></el-icon></span>
                <h3>买家履约档案</h3>
              </div>
            </div>

            <div class="info-list">
              <div class="info-item">
                <span class="item-label">买家账号</span>
                <span class="item-val font-semibold">{{ detail.username || '匿名买家' }}</span>
              </div>
              <div class="info-item">
                <span class="item-label">收货人</span>
                <span class="item-val">{{ detail.contactName || '未留姓名' }}</span>
              </div>
              <div class="info-item">
                <span class="item-label">联系电话</span>
                <span class="item-val phone-val">
                  {{ detail.contactPhone || '未留电话' }}
                  <el-button
                    v-if="detail.contactPhone"
                    link
                    type="primary"
                    size="small"
                    class="copy-btn"
                    @click="copyText(detail.contactPhone, '电话号码')"
                  >复制</el-button>
                </span>
              </div>
              <div class="info-item full">
                <span class="item-label">送达地址</span>
                <span class="item-val address-val">{{ detail.deliveryAddress || '用户未填写详细配送地址' }}</span>
              </div>
              <div class="info-item full" v-if="detail.remark">
                <span class="item-label">买家备注</span>
                <span class="item-val remark-highlight">{{ detail.remark }}</span>
              </div>
            </div>
          </div>

          <!-- 2. 履约商家信息 -->
          <div class="panel-card shop-card">
            <div class="panel-header">
              <div class="header-title-group">
                <span class="panel-icon-box"><el-icon><Shop /></el-icon></span>
                <h3>商户履约主体</h3>
              </div>
            </div>

            <div class="info-list">
              <div class="info-item">
                <span class="item-label">商铺名称</span>
                <span class="item-val font-semibold">{{ detail.shopName || detail.merchantName || '-' }}</span>
              </div>
              <div class="info-item" v-if="detail.merchantId">
                <span class="item-label">商户 ID</span>
                <span class="item-val font-mono">
                  #{{ detail.merchantId }}
                  <el-button
                    link
                    type="primary"
                    size="small"
                    class="copy-btn"
                    @click="copyText(String(detail.merchantId), '商户ID')"
                  >复制</el-button>
                </span>
              </div>
              <div class="info-item" v-if="detail.merchantPhone">
                <span class="item-label">商家电话</span>
                <span class="item-val phone-val">{{ detail.merchantPhone }}</span>
              </div>
            </div>
          </div>

          <!-- 3. 订单基础时间属性 -->
          <div class="panel-card timeline-card">
            <div class="panel-header">
              <div class="header-title-group">
                <span class="panel-icon-box"><el-icon><Timer /></el-icon></span>
                <h3>交易生命周期</h3>
              </div>
            </div>

            <div class="info-list">
              <div class="info-item">
                <span class="item-label">订单编号</span>
                <span class="item-val font-mono">
                  {{ detail.orderNo || '-' }}
                  <el-button
                    v-if="detail.orderNo"
                    link
                    type="primary"
                    size="small"
                    class="copy-btn"
                    @click="copyText(detail.orderNo, '订单号')"
                  >复制</el-button>
                </span>
              </div>
              <div class="info-item">
                <span class="item-label">下单时间</span>
                <span class="item-val">{{ formatDateTime(detail.createTime) }}</span>
              </div>
              <div class="info-item" v-if="detail.payTime">
                <span class="item-label">支付时间</span>
                <span class="item-val">{{ formatDateTime(detail.payTime) }}</span>
              </div>
              <div class="info-item" v-if="detail.finishTime">
                <span class="item-label">完成时间</span>
                <span class="item-val">{{ formatDateTime(detail.finishTime) }}</span>
              </div>
              <div class="info-item" v-if="detail.cancelTime">
                <span class="item-label">取消时间</span>
                <span class="item-val">{{ formatDateTime(detail.cancelTime) }}</span>
              </div>
            </div>
          </div>
        </div>
      </div>
    </template>
    <el-empty v-else description="未找到该订单，请返回列表重新查询">
      <el-button @click="router.push('/admin/orders')">查看订单列表</el-button>
    </el-empty>
  </div>
</template>

<script setup>
import OrderFulfillmentPanel from '@/components/business/OrderFulfillmentPanel.vue'
import AfterSalePanel from '@/components/business/AfterSalePanel.vue'
import OrderChargeSummary from '@/components/business/OrderChargeSummary.vue'
import { onMounted, onUnmounted, ref, computed, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowLeft, Check, Close, Document, Goods, Money, Shop, Timer, User, WarningFilled } from '@element-plus/icons-vue'
import AsyncState from '@/components/common/AsyncState.vue'
import ConsolePageHeader from '@/components/common/ConsolePageHeader.vue'
import { getAdminOrderDetail, resolveArbitration } from '@/api/adminOrder'
import { subscribeOrderRefresh } from '@/utils/orderNotificationRefresh'
import { formatStatus, statusTagType } from '@/utils/orderStatusDisplay'
import { formatRefundStatus, hasRefundState, refundStatusTagType, refundStatusHint, isZeroAmountRefund } from '@/utils/refundStatusDisplay'

const route = useRoute()
const router = useRouter()
const detail = ref({})
const paymentDescription = computed(() => {
  if (detail.value.status === 'REFUNDED' || ['SUCCESS', 'REFUNDED'].includes(detail.value.refundStatus)) return refundStatusHint('REFUNDED', detail.value.totalAmount)
  if (detail.value.paymentStatus === 'PAID') return '在线支付已入账'
  if (detail.value.status === 'PENDING_PAYMENT') return '等待支付'
  if (detail.value.status === 'CANCELLED') return '订单已取消'
  return '请查看订单支付与退款状态'
})
const loading = ref(true)
const loadError = ref('')
const actionLoadingType = ref('')
let unsubscribeOrderRefresh = null
let latestRequestId = 0

const loadData = async (showLoading = true) => {
  const requestId = ++latestRequestId
  const silent = showLoading === false
  if (!silent) loading.value = true
  loadError.value = ''
  try {
    const res = await getAdminOrderDetail(route.params.id)
    if (requestId !== latestRequestId) return
    if (res.code !== 200) throw new Error(res.message || '订单详情加载失败')
    detail.value = res.data || {}
  } catch (error) {
    if (requestId !== latestRequestId) return
    if (!silent || !detail.value.id) {
      loadError.value = error.message || '订单详情加载失败，请稍后重试'
    }
  } finally {
    if (requestId === latestRequestId) loading.value = false
  }
}

const goBack = () => {
  if (route.query.from === 'orders') {
    const { orderNo, status, refundStatus, current, size } = route.query
    router.push({ path: '/admin/orders', query: { orderNo, status, refundStatus, current, size } })
  } else {
    router.back()
  }
}

const formatDateTime = (val) => {
  if (!val) return '-'
  return String(val).replace('T', ' ').slice(0, 19)
}

const copyText = (text, label = '内容') => {
  if (!text) return
  if (navigator?.clipboard?.writeText) {
    navigator.clipboard.writeText(text).then(() => {
      ElMessage.success(`${label}已复制到剪贴板`)
    }).catch(() => {
      ElMessage.info(`请手动复制：${text}`)
    })
  } else {
    ElMessage.info(`请手动复制：${text}`)
  }
}

const totalQuantity = computed(() => {
  if (!detail.value.items) return 0
  return detail.value.items.reduce((sum, item) => sum + (item.quantity || 0), 0)
})

onMounted(() => {
  loadData()
  unsubscribeOrderRefresh = subscribeOrderRefresh(() => loadData(false), { orderId: route.params.id })
})

// 从通知切换订单时，路由会复用详情组件，必须同步切换订阅与数据。
watch(() => route.params.id, () => {
  if (unsubscribeOrderRefresh) unsubscribeOrderRefresh()
  detail.value = {}
  unsubscribeOrderRefresh = subscribeOrderRefresh(() => loadData(false), { orderId: route.params.id })
  loadData()
})

onUnmounted(() => {
  latestRequestId++
  if (unsubscribeOrderRefresh) unsubscribeOrderRefresh()
})

const handleArbitration = async (approve) => {
  if (actionLoadingType.value) return
  const actionText = approve ? '支持退款' : '驳回申诉'
  try {
    const { value: note } = await ElMessageBox.prompt(
      approve
        ? `确认平台支持用户退款？${detail.value.resourceCompensationDescription || '系统将按退款发起阶段处理关联资源'}，操作不可撤销。`
        : '确认驳回用户申诉？用户将无法再次发起申诉，请谨慎操作。',
      `仲裁裁决 — ${actionText}`,
      {
        confirmButtonText: `确认${actionText}`,
        customClass: 'admin-polish-dialog',
        cancelButtonText: '再想想',
        type: approve ? 'success' : 'warning',
        inputPlaceholder: '请输入裁决说明（可留空）',
        inputType: 'textarea'
      }
    )
    actionLoadingType.value = approve ? 'approve' : 'reject'
    await resolveArbitration(route.params.id, { approve, note: note || '' })
    ElMessage.success(approve ? '已支持退款，款项将原路退回' : '已驳回申诉，订单争议纠纷终结')
    await loadData(false)
  } catch (error) {
    if (error !== 'cancel') ElMessage.error(error.message || '操作失败')
  } finally {
    actionLoadingType.value = ''
  }
}
</script>

<style scoped lang="scss">
.admin-order-detail {
  padding-bottom: 48px;
}

.header-status {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;

  .arbitrate-btn {
    font-weight: 600;
  }
}

/* 1. 顶部 4 列扁平轻量 KPI 条 */
.kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
  margin-bottom: 20px;
}

.kpi-card {
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 14px;
  background: var(--surface);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg, 14px);
  padding: 16px 18px;
  box-shadow: var(--shadow-1);
}

.kpi-icon-box {
  display: grid;
  width: 44px;
  height: 44px;
  place-items: center;
  border-radius: var(--radius-md, 10px);
  font-size: 20px;
  flex-shrink: 0;
}

.tone-brand {
  .kpi-icon-box { background: var(--brand-50); color: var(--text-brand); }
  .kpi-value { color: var(--text-brand); }
}
.tone-user {
  .kpi-icon-box { background: var(--status-info-soft); color: var(--info); }
}
.tone-shop {
  .kpi-icon-box { background: var(--status-warning-soft); color: var(--text-brand); }
}
.tone-time {
  .kpi-icon-box { background: var(--surface-strong); color: var(--text-secondary); }
}

.kpi-content {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;

  .kpi-label {
    font-size: 12px;
    color: var(--text-secondary);
  }

  .kpi-value {
    font-size: 17px;
    font-weight: 800;
    color: var(--gray-900);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;

    small {
      font-size: 13px;
      margin-right: 1px;
    }
  }

  .kpi-hint {
    font-size: 11.5px;
    color: var(--text-secondary);
    overflow-wrap: anywhere;
  }
}

/* 2. 争议与售后仲裁面板 */
.arbitration-panel {
  background: var(--status-warning-soft);
  border: 1px solid color-mix(in srgb, var(--warning) 35%, var(--border-default));
  border-radius: var(--radius-lg, 14px);
  padding: 20px 22px;
  margin-bottom: 20px;
  box-shadow: var(--shadow-1);
}

.arbitration-header {
  flex-wrap: wrap;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding-bottom: 14px;
  border-bottom: 1px solid color-mix(in srgb, var(--warning) 20%, transparent);
}

.arbitration-title-group {
  display: flex;
  align-items: center;
  gap: 12px;
}

.arbitration-icon-box {
  display: grid;
  width: 32px;
  height: 32px;
  place-items: center;
  border-radius: var(--radius-full, 999px);
  background: color-mix(in srgb, var(--warning) 25%, transparent);
  color: var(--text-brand);
  font-size: 18px;
}

.arbitration-title {
  display: flex;
  flex-direction: column;
  gap: 2px;

  h3 {
    font-size: 16px;
    font-weight: 800;
    color: var(--text-brand);
    margin: 0;
  }
  small {
    font-size: 12.5px;
    color: var(--text-secondary);
  }
}

.arbitration-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
  margin-top: 14px;
}

.dispute-statement-box {
  background: var(--surface);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-md, 10px);
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
  gap: 10px;

  .statement-tag {
    display: flex;
    align-items: center;
    gap: 6px;
    font-size: 12px;
    font-weight: 700;
    color: var(--gray-700);
    padding-bottom: 6px;
    border-bottom: 1px solid var(--border-subtle);
  }

  .statement-body {
    display: flex;
    flex-direction: column;
    gap: 6px;
    font-size: 13px;
  }

  .statement-row {
    display: flex;
    align-items: baseline;
    gap: 8px;

    .label {
      color: var(--text-secondary);
      flex-shrink: 0;
      width: 65px;
    }
    .value {
      color: var(--text-primary);
      overflow-wrap: anywhere;

      &.font-semibold {
        font-weight: 700;
        color: var(--gray-900);
      }
      &.reject-value {
        color: var(--text-danger);
        font-weight: 600;
      }
    }
  }
}

.arbitration-action-bar {
  margin-top: 16px;
  padding-top: 14px;
  border-top: 1px solid color-mix(in srgb, var(--warning) 20%, transparent);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;

  .action-hint {
    font-size: 13px;
    color: var(--gray-700);
    strong { color: var(--text-brand); }
  }

  .action-buttons {
    display: flex;
    gap: 10px;
  }
}

/* 3. 双栏主体布局 */
.order-main-layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(280px, 380px);
  gap: 20px;
  align-items: start;
}

.layout-left,
.layout-right {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 20px;
}

/* 通用面板卡片 */
.panel-card {
  background: var(--surface);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg, 14px);
  padding: 20px 22px;
  box-shadow: var(--shadow-1);
}

.panel-header {
  flex-wrap: wrap;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 16px;
}

.header-title-group {
  display: flex;
  align-items: center;
  gap: 10px;

  h3 {
    font-size: 15px;
    font-weight: 700;
    color: var(--gray-900);
    margin: 0;
  }
}

.panel-icon-box {
  display: grid;
  width: 28px;
  height: 28px;
  place-items: center;
  border-radius: var(--radius-md, 8px);
  background: var(--surface-soft);
  color: var(--text-brand);
  font-size: 15px;
}

.count-pill {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-brand);
  background: var(--brand-50);
  padding: 2px 10px;
  border-radius: var(--radius-full, 999px);
}

/* 商品表格样式 */
.item-cell {
  display: flex;
  align-items: center;
  gap: 12px;
}

.item-avatar {
  width: 36px;
  height: 36px;
  border-radius: var(--radius-md, 8px);
  background: var(--surface-strong);
  color: var(--text-brand);
  font-weight: 800;
  display: grid;
  place-items: center;
  font-size: 14px;
  flex-shrink: 0;
}

.item-info {
  flex: 1;
  min-width: 0;

  .item-name {
    font-size: 13.5px;
    font-weight: 700;
    color: var(--gray-900);
  }
  .item-tags {
    margin-top: 3px;
  }
}

.spec-badge {
  display: inline-block;
  padding: 1px 6px;
  background: var(--surface-soft);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-full, 999px);
  font-size: 11px;
  color: var(--gray-700);
}

.price-val {
  font-size: 13.5px;
  color: var(--text-secondary);
}

.qty-val {
  font-size: 14px;
  font-weight: 700;
  color: var(--text-primary);
}

.amount-val {
  font-size: 14px;
  font-weight: 700;
  color: var(--gray-900);
}

/* 结算汇总区 */
.settlement-summary {
  margin-top: 16px;
  padding-top: 14px;
  border-top: 1px solid var(--border-subtle);
  display: flex;
  flex-direction: column;
  gap: 8px;
  align-items: flex-end;
}

.summary-row {
  display: flex;
  align-items: center;
  gap: 16px;
  font-size: 13px;
  color: var(--text-secondary);

  .value {
    color: var(--gray-700);
    font-weight: 600;
    min-width: 80px;
    text-align: right;
  }

  .discount-value {
    color: var(--text-success);
  }

  &.total-row {
    margin-top: 4px;
    padding-top: 8px;
    border-top: 1px dashed var(--border-subtle);

    .label {
      font-size: 14px;
      font-weight: 700;
      color: var(--gray-900);
    }

    .total-amount {
      font-family: var(--font-display, inherit);
      font-size: 24px;
      font-weight: 800;
      color: var(--text-brand);

      small {
        font-size: 14px;
        margin-right: 1px;
      }
    }
  }
}

/* 键值对列表（买家 & 商家 & 时间线） */
.info-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.info-item {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  font-size: 13px;
  gap: 10px;

  .item-label {
    color: var(--text-secondary);
    flex-shrink: 0;
    width: 65px;
  }

  .item-val {
    flex: 1;
    text-align: right;
    color: var(--text-primary);
    overflow-wrap: anywhere;

    &.font-semibold {
      font-weight: 700;
      color: var(--gray-900);
    }
    &.font-mono {
      font-family: var(--font-mono, monospace);
    }
    &.phone-val {
      font-weight: 600;
    }
    &.address-val {
      line-height: 1.5;
    }
    &.remark-highlight {
      font-weight: 600;
      color: var(--text-brand);
    }
  }

  &.full {
    align-items: flex-start;
  }
}

.copy-btn {
  margin-left: 6px;
  padding: 0 4px;
  height: auto;
  font-size: 11.5px;
}

.kpi-value.font-display { white-space: normal; overflow: visible; overflow-wrap: anywhere; }
.total-amount { overflow-wrap: anywhere; }
.summary-row .value { min-width: 0; }
.statement-row .value { min-width: 0; }

@media (max-width: 540px) {
  .arbitration-panel, .panel-card { padding: 16px; }
  .arbitration-title-group { min-width: 0; }
  .arbitration-title { min-width: 0; }
  .summary-row.total-row { flex-wrap: wrap; gap: 8px; }
  .arbitration-action-bar .action-buttons { flex-wrap: wrap; gap: 8px; }
}

@media (max-width: 1080px) {
  .kpi-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}

@media (max-width: 860px) {
  .order-main-layout {
    grid-template-columns: 1fr;
  }
  .arbitration-grid {
    grid-template-columns: 1fr;
  }
  .arbitration-action-bar {
    flex-direction: column;
    align-items: flex-start;
  }
  .kpi-grid {
    grid-template-columns: 1fr;
  }
}
</style>
