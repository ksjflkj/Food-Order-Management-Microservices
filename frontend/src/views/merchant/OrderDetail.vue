<template>
  <div class="console-page merchant-polish merchant-order-detail">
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
          <el-tag :type="orderStatusTagType(detail.status)" effect="light" round>
            {{ formatMerchantOrderStatus(detail.status) }}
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

          <!-- 待接单按钮 -->
          <el-button
            v-if="detail.canAccept && detail.fulfillmentVersion !== 1"
            type="primary"
            class="action-btn-primary"
            round
            :loading="actionLoadingType === 'accept'"
            :disabled="Boolean(actionLoadingType)"
            @click="handleAccept"
          >
            <el-icon><Check /></el-icon>立即接单
          </el-button>

          <!-- 完成出餐按钮 -->
          <el-button
            v-if="detail.canMarkReady && detail.fulfillmentVersion !== 1"
            type="success"
            class="action-btn-success"
            round
            :loading="actionLoadingType === 'complete'"
            :disabled="Boolean(actionLoadingType)"
            @click="handleComplete"
          >
            <el-icon><Select /></el-icon>完成出餐
          </el-button>

          <!-- 退款审核按钮 -->
          <template v-if="detail.canReviewRefund">
            <el-button
              type="success"
              round
              :loading="actionLoadingType === 'agree-refund'"
              :disabled="Boolean(actionLoadingType)"
              @click="handleAgreeRefund"
            >
              <el-icon><CircleCheck /></el-icon>同意退款
            </el-button>
            <el-button
              type="danger"
              plain
              round
              :loading="actionLoadingType === 'reject-refund'"
              :disabled="Boolean(actionLoadingType)"
              @click="handleRejectRefund"
            >
              <el-icon><CircleClose /></el-icon>拒绝退款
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
      <OrderFulfillmentPanel :order="detail" role="MERCHANT" @changed="loadData(false)" />
      <AfterSalePanel :order="detail" role="MERCHANT" :focus-after-sale-id="route.query.afterSaleId" @changed="loadData(false)" />
      <!-- 1. 业务流转进度指示卡片（Workflow Banner） -->
      <div class="workflow-card">
        <div class="workflow-header">
          <div class="workflow-status-info">
            <span class="workflow-pulse" :class="orderStatusClass(detail.status)"></span>
            <div class="workflow-title-wrap">
              <strong>{{ getStatusWorkflowHeadline(detail) }}</strong>
              <small>{{ getStatusWorkflowSubhead(detail) }}</small>
            </div>
          </div>

          <!-- 快捷操作区（直接在状态栏提供，方便商家无须上下翻找） -->
          <div v-if="detail.canAccept || detail.canMarkReady || detail.canReviewRefund" class="workflow-quick-actions">
            <el-button
              v-if="detail.canAccept && detail.fulfillmentVersion !== 1"
              type="primary"
              class="quick-action-btn"
              round
              :loading="actionLoadingType === 'accept'"
              :disabled="Boolean(actionLoadingType)"
              @click="handleAccept"
            >
              <el-icon><Check /></el-icon>立即接单制作
            </el-button>

            <el-button
              v-if="detail.canMarkReady && detail.fulfillmentVersion !== 1"
              type="success"
              class="quick-action-btn"
              round
              :loading="actionLoadingType === 'complete'"
              :disabled="Boolean(actionLoadingType)"
              @click="handleComplete"
            >
              <el-icon><Select /></el-icon>标记出餐完成
            </el-button>
          </div>
        </div>

        <!-- 流程步骤条 -->
        <div class="workflow-steps-wrap">
          <el-steps :active="workflowState.active" finish-status="success" align-center class="custom-steps">
            <el-step
              v-for="(step, idx) in workflowState.steps"
              :key="idx"
              :title="step.title"
              :description="step.description"
              :status="step.status"
            />
          </el-steps>
        </div>
      </div>

      <!-- 2. 主体 2:1 响应式双栏 -->
      <div class="order-main-layout">
        <!-- 左侧核心区：商品出餐清单 + 结算明细 (约 62%) -->
        <div class="layout-left">
          <!-- 出餐清单卡片 -->
          <div class="panel-card dishes-card">
            <div class="panel-header">
              <div class="header-title-group">
                <span class="panel-icon-box"><el-icon><Goods /></el-icon></span>
                <h3>出餐清单与商品明细</h3>
              </div>
              <span class="count-pill">共计 {{ totalQuantity }} 件商品</span>
            </div>

            <div class="dishes-list">
              <div v-for="(item, idx) in detail.items || []" :key="item.dishId || idx" class="dish-item-row">
                <div class="dish-avatar">
                  {{ item.dishName ? item.dishName.charAt(0) : '餐' }}
                </div>
                <div class="dish-info">
                  <div class="dish-name">{{ item.dishName }}</div>
                  <div v-if="item.dishTags" class="dish-tags">
                    <span class="spec-badge">{{ item.dishTags }}</span>
                  </div>
                </div>
                <div class="dish-price">¥{{ item.price }}</div>
                <div class="dish-qty">
                  <span class="qty-highlight">× {{ item.quantity }}</span>
                </div>
                <div class="dish-amount">¥{{ item.amount }}</div>
              </div>
            </div>

            <!-- 金额汇总 -->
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
                <span class="label">优惠减免：</span>
                <span class="value discount-value">-¥{{ detail.discountAmount }}</span>
              </div>
              <div class="summary-row total-row">
                <span class="label">订单应付合计：</span>
                <span class="value total-amount">
                  <small>¥</small>{{ detail.totalAmount || '0.00' }}
                </span>
              </div>
              </template>
            </div>
          </div>

          <!-- 售后退款处理卡片（如有售后） -->
          <div v-if="hasRefundState(detail.refundStatus) || detail.refundReason || detail.refundRejectReason" class="panel-card refund-card">
            <div class="panel-header">
              <div class="header-title-group">
                <span class="panel-icon-box refund-icon"><el-icon><Money /></el-icon></span>
                <h3 class="refund-title">{{ detail.refundMode === 'AFTER_SALES' ? '售后退款记录' : '退款申请信息' }}</h3>
              </div>
              <el-tag :type="refundStatusTagType(detail.refundStatus)" effect="light" size="small" round>
                {{ formatRefundStatus(detail.refundStatus, detail.totalAmount) }}
              </el-tag>
            </div>

            <div class="refund-body">
              <div class="refund-info-item" v-if="detail.refundReason">
                <span class="info-label">退款原因：</span>
                <span class="info-text reason-text">{{ detail.refundReason }}</span>
              </div>
              <div class="refund-info-item" v-if="detail.refundTime">
                <span class="info-label">申请时间：</span>
                <span class="info-text">{{ formatDateTime(detail.refundTime) }}</span>
              </div>
              <div class="refund-info-item" v-if="detail.refundRejectReason">
                <span class="info-label">驳回理由：</span>
                <span class="info-text reject-text">{{ detail.refundRejectReason }}</span>
              </div>
              <div class="refund-info-item" v-if="detail.resourceCompensationDescription">
                <span class="info-label">资源处理：</span>
                <span class="info-text">{{ isZeroAmountRefund(detail.refundStatus, detail.totalAmount) ? refundStatusHint(detail.refundStatus, detail.totalAmount) : detail.resourceCompensationDescription }}</span>
              </div>

              <!-- 审核操作栏 -->
              <div v-if="detail.canReviewRefund" class="refund-action-bar">
                <el-button
                  type="success"
                  size="default"
                  round
                  :loading="actionLoadingType === 'agree-refund'"
                  :disabled="Boolean(actionLoadingType)"
                  @click="handleAgreeRefund"
                >
                  <el-icon><CircleCheck /></el-icon>同意退款
                </el-button>
                <el-button
                  type="danger"
                  plain
                  size="default"
                  round
                  :loading="actionLoadingType === 'reject-refund'"
                  :disabled="Boolean(actionLoadingType)"
                  @click="handleRejectRefund"
                >
                  <el-icon><CircleClose /></el-icon>拒绝退款
                </el-button>
              </div>
            </div>
          </div>
        </div>

        <!-- 右侧作业信息区：买家备注 + 配送地址 + 订单属性 (约 38%) -->
        <div class="layout-right">
          <!-- 1. 买家备注（最关键出餐信息，醒目置顶） -->
          <div class="panel-card remark-card" :class="{ 'has-remark': Boolean(detail.remark) }">
            <div class="panel-header">
              <div class="header-title-group">
                <span class="panel-icon-box remark-icon"><el-icon><ChatDotSquare /></el-icon></span>
                <h3>买家备注</h3>
              </div>
              <span v-if="detail.remark" class="urgent-pill">请重点注意</span>
            </div>
            <div class="remark-content">
              <p v-if="detail.remark" class="remark-highlight">{{ detail.remark }}</p>
              <p v-else class="remark-empty">买家未留下特殊备注说明</p>
            </div>
          </div>

          <!-- 2. 配送与收货信息 -->
          <div class="panel-card delivery-card">
            <div class="panel-header">
              <div class="header-title-group">
                <span class="panel-icon-box"><el-icon><Location /></el-icon></span>
                <h3>配送信息</h3>
              </div>
            </div>

            <div class="info-list">
              <div class="info-item">
                <span class="item-label">收货人</span>
                <span class="item-val font-semibold">{{ detail.contactName || detail.username || '未留姓名' }}</span>
              </div>
              <div class="info-item">
                <span class="item-label">联系电话</span>
                <span class="item-val phone-val">
                  {{ detail.contactPhone || '暂无电话' }}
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
                <span class="item-val address-val">{{ detail.deliveryAddress || '用户自提或未填写配送地址' }}</span>
              </div>
            </div>
          </div>

          <!-- 3. 订单基础属性卡片 -->
          <div class="panel-card meta-card">
            <div class="panel-header">
              <div class="header-title-group">
                <span class="panel-icon-box"><el-icon><Document /></el-icon></span>
                <h3>订单基础信息</h3>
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
                    @click="copyText(detail.orderNo, '订单编号')"
                  >复制</el-button>
                </span>
              </div>
              <div class="info-item">
                <span class="item-label">下单时间</span>
                <span class="item-val">{{ formatDateTime(detail.createTime) }}</span>
              </div>
              <div class="info-item">
                <span class="item-label">支付状态</span>
                <span class="item-val">
                  <span class="status-dot" :class="paymentStatusType(detail.status)"></span>
                  {{ paymentStatusText(detail.status) }}
                </span>
              </div>
              <div class="info-item" v-if="detail.sourceType">
                <span class="item-label">订单类型</span>
                <span class="item-val">{{ detail.sourceType === 'SECKILL' ? '秒杀特惠单' : '外卖标准单' }}</span>
              </div>
            </div>
          </div>
        </div>
      </div>
    </template>
    <el-empty v-else description="订单不存在或暂不可查看"><el-button @click="goBack">返回订单列表</el-button></el-empty>
  </div>
</template>

<script setup>
import OrderFulfillmentPanel from '@/components/business/OrderFulfillmentPanel.vue'
import AfterSalePanel from '@/components/business/AfterSalePanel.vue'
import { fulfillmentHint } from '@/utils/orderFulfillment'
import OrderChargeSummary from '@/components/business/OrderChargeSummary.vue'
import { onMounted, onUnmounted, ref, computed, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getMerchantOrderDetail, acceptMerchantOrder, completeMerchantOrder, agreeRefund, rejectRefund } from '@/api/merchantOrder'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowLeft, ChatDotSquare, Check, CircleCheck, CircleClose, Document, Goods, Location, Money, Select } from '@element-plus/icons-vue'
import { subscribeOrderRefresh } from '@/utils/orderNotificationRefresh'
import AsyncState from '@/components/common/AsyncState.vue'
import ConsolePageHeader from '@/components/common/ConsolePageHeader.vue'
import { formatMerchantOrderStatus } from '@/utils/orderStatusDisplay'
import { formatRefundStatus, hasRefundState, refundStatusTagType, refundStatusHint, isZeroAmountRefund } from '@/utils/refundStatusDisplay'

const route = useRoute()
const router = useRouter()
const detail = ref({})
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
    const res = await getMerchantOrderDetail(route.params.id)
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
  if (route.query?.fromTab) {
    router.push({
      path: '/merchant/orders',
      query: {
        tab: route.query.fromTab,
        ...(route.query.fromPage ? { page: route.query.fromPage } : {}),
        ...(route.query.fromKw ? { kw: route.query.fromKw } : {})
      }
    })
    return
  }
  if (typeof window !== 'undefined' && window.history && window.history.length > 1) {
    router.back()
  } else {
    router.push('/merchant/orders')
  }
}

const copyText = (text, label = '内容') => {
  if (!text) return
  if (navigator?.clipboard?.writeText) {
    navigator.clipboard.writeText(text).then(() => {
      ElMessage.success(`${label}已复制到剪贴板`)
    }).catch(() => {
      ElMessage.info(`复制失败，请手动选择复制：${text}`)
    })
  } else {
    ElMessage.info(`请手动复制：${text}`)
  }
}

const handleAccept = async () => {
  if (actionLoadingType.value) return
  try {
    await ElMessageBox.confirm('确认立即接单并开始备餐制作吗？', '接单确认', {
      customClass: 'merchant-polish-dialog',
      type: 'warning',
      confirmButtonText: '确认接单',
      cancelButtonText: '取消'
    })
    actionLoadingType.value = 'accept'
    await acceptMerchantOrder(route.params.id)
    ElMessage.success('接单成功，请尽快备餐制作！')
    await loadData(false)
  } catch (error) {
    if (error !== 'cancel') {
      ElMessage.error(error.message || '接单失败')
    }
  } finally {
    actionLoadingType.value = ''
  }
}

const handleComplete = async () => {
  if (actionLoadingType.value) return
  try {
    await ElMessageBox.confirm('确认该订单所有菜品已出餐完成吗？', '完成出餐确认', {
      customClass: 'merchant-polish-dialog',
      type: 'info',
      confirmButtonText: '确认完成出餐',
      cancelButtonText: '取消'
    })
    actionLoadingType.value = 'complete'
    await completeMerchantOrder(route.params.id)
    ElMessage.success('订单出餐完成！')
    await loadData(false)
  } catch (error) {
    if (error !== 'cancel') {
      ElMessage.error(error.message || '完成订单失败')
    }
  } finally {
    actionLoadingType.value = ''
  }
}

const handleAgreeRefund = async () => {
  if (actionLoadingType.value) return
  try {
    await ElMessageBox.confirm(
      `${detail.value.resourceCompensationDescription || '退款到账后将按订单阶段处理关联资源'}，操作不可撤销。`,
      '同意退款确认',
      { type: 'warning', confirmButtonText: '确认同意退款', cancelButtonText: '再想想' }
    )
    actionLoadingType.value = 'agree-refund'
    const res = await agreeRefund(route.params.id)
    ElMessage.success(res.message || '已同意退款')
    await loadData(false)
  } catch (error) {
    if (error !== 'cancel') {
      ElMessage.error(error.message || '操作失败')
    }
  } finally {
    actionLoadingType.value = ''
  }
}

const handleRejectRefund = async () => {
  if (actionLoadingType.value) return
  try {
    const { value: rejectReason } = await ElMessageBox.prompt(
      '请输入拒绝退款的理由，用户将看到此说明。',
      '拒绝退款',
      {
        confirmButtonText: '确认拒绝',
        cancelButtonText: '取消',
        inputPlaceholder: '例如：餐品已制作完成且送出，不支持退款',
        inputType: 'textarea',
        inputValidator: value => Boolean(value && value.trim()) || '拒绝原因不能为空',
      }
    )
    actionLoadingType.value = 'reject-refund'
    const res = await rejectRefund(route.params.id, { rejectReason: rejectReason.trim() })
    ElMessage.success(res.message || '已拒绝退款申请')
    await loadData(false)
  } catch (error) {
    if (error !== 'cancel') {
      ElMessage.error(error.message || '操作失败')
    }
  } finally {
    actionLoadingType.value = ''
  }
}

const totalQuantity = computed(() => {
  if (!detail.value.items) return 0
  return detail.value.items.reduce((sum, item) => sum + (item.quantity || 0), 0)
})

const orderStatusTagType = (status) => {
  const map = {
    PENDING_PAYMENT: 'warning',
    PAID: 'danger',
    ACCEPTED: 'primary',
    READY_FOR_RECEIPT: 'success',
    RECEIVED: 'success',
    COMPLETED: 'success',
    CANCELLED: 'info',
    REFUNDED: 'info',
    REFUND_PENDING: 'warning',
  }
  return map[status] || 'info'
}

const orderStatusClass = (status) => {
  if (status === 'PAID') return 'is-urgent'
  if (status === 'ACCEPTED') return 'is-processing'
  if (status === 'READY_FOR_RECEIPT' || status === 'COMPLETED' || status === 'RECEIVED') return 'is-success'
  if (status === 'CANCELLED' || status === 'REFUNDED') return 'is-muted'
  return 'is-warning'
}

const formatDateTime = (val) => {
  if (!val) return '-'
  return String(val).replace('T', ' ').slice(0, 19)
}

const formatTimeOnly = (t) => {
  if (!t) return ''
  const clean = String(t).replace('T', ' ')
  if (clean.includes(' ')) {
    return clean.split(' ')[1]?.slice(0, 8) || clean
  }
  return clean
}

const workflowState = computed(() => {
  const d = detail.value || {}
  const status = d.status
  const refundStatus = d.refundStatus
  const isRefunded = status === 'REFUNDED' || refundStatus === 'SUCCESS' || refundStatus === 'REFUNDED'
  const isRefunding = refundStatus === 'PENDING' || refundStatus === 'REFUND_PENDING' || status === 'REFUND_PENDING'
  const isCancelled = status === 'CANCELLED'

  // 1. 退款分支（退款中 / 已退款）
  if (isRefunded || isRefunding) {
    const steps = [
      {
        title: '买家下单',
        description: formatTimeOnly(d.createTime) || '已提交',
        status: 'success'
      },
      {
        title: '支付成功',
        description: formatTimeOnly(d.payTime) || '已付款',
        status: 'success'
      }
    ]

    // 如果退款前商家确实接单了（如出餐后售后退款场景）
    if (d.acceptTime || d.merchantAcceptTime || ['ACCEPTED', 'READY_FOR_RECEIPT', 'RECEIVED', 'COMPLETED'].includes(d.refundOriginStatus)) {
      steps.push({
        title: '商家接单',
        description: formatTimeOnly(d.acceptTime || d.merchantAcceptTime) || '已接单',
        status: 'success'
      })
    }

    // 申请退款节点
    steps.push({
      title: '申请退款',
      description: formatTimeOnly(d.refundTime) || '已申请',
      status: 'success'
    })

    // 退款完成 / 审批中
    if (isRefunded) {
      steps.push({
        title: '退款完成',
        description: formatTimeOnly(d.refundTime || d.finishTime || d.updateTime) || '退款已到账',
        status: 'success'
      })
    } else {
      steps.push({
        title: '退款处理中',
        description: '待商家/平台审批',
        status: 'process'
      })
    }

    return {
      steps,
      active: isRefunded ? steps.length : steps.length - 1
    }
  }

  // 2. 取消订单分支（未支付超时 / 取消）
  if (isCancelled) {
    return {
      steps: [
        {
          title: '买家下单',
          description: formatTimeOnly(d.createTime) || '已提交',
          status: 'success'
        },
        {
          title: '订单取消',
          description: formatTimeOnly(d.cancelTime || d.updateTime) || '未支付已取消',
          status: 'wait'
        }
      ],
      active: 2
    }
  }

  // 3. 正常履约分支
  const isPaid = d.status !== 'PENDING_PAYMENT'
  const isAccepted = ['ACCEPTED', 'READY_FOR_RECEIPT', 'RECEIVED', 'COMPLETED'].includes(d.status)
  const isReady = ['READY_FOR_RECEIPT', 'RECEIVED', 'COMPLETED'].includes(d.status)
  const isFinished = ['RECEIVED', 'COMPLETED'].includes(d.status)

  const steps = [
    {
      title: '买家下单',
      description: formatTimeOnly(d.createTime) || '已提交',
      status: 'success'
    },
    {
      title: '支付成功',
      description: isPaid ? (formatTimeOnly(d.payTime) || '已付款') : '等待买家支付',
      status: isPaid ? 'success' : 'process'
    },
    {
      title: '商家接单',
      description: isAccepted ? (formatTimeOnly(d.acceptTime || d.merchantAcceptTime) || '已接单') : (d.status === 'PAID' ? '等待商家接单' : ''),
      status: isAccepted ? 'success' : (d.status === 'PAID' ? 'process' : 'wait')
    },
    {
      title: '制作出餐',
      description: isReady ? (formatTimeOnly(d.readyTime) || '出餐完成') : (d.status === 'ACCEPTED' ? '备餐制作中' : ''),
      status: isReady ? 'success' : (d.status === 'ACCEPTED' ? 'process' : 'wait')
    },
    {
      title: '已收货完成',
      description: isFinished ? (formatTimeOnly(d.finishTime || d.receiveTime) || '交易完成') : (d.status === 'READY_FOR_RECEIPT' ? '等待取餐/收货' : ''),
      status: isFinished ? 'success' : (d.status === 'READY_FOR_RECEIPT' ? 'process' : 'wait')
    }
  ]

  let active = 1
  if (d.status === 'PAID') active = 2
  else if (d.status === 'ACCEPTED') active = 3
  else if (d.status === 'READY_FOR_RECEIPT') active = 4
  else if (isFinished) active = 5

  return { steps, active }
})

const getStatusWorkflowHeadline = (order) => {
  if (order.status === 'REFUNDED' || ['SUCCESS', 'REFUNDED'].includes(order.refundStatus)) return '退款已完成'
  if (hasRefundState(order.refundStatus)) return '退款与售后处理中'
  const map = {
    PENDING_PAYMENT: '等待买家支付中',
    PAID: '新订单已支付，请尽快接单制作！',
    ACCEPTED: '已接单，后厨备餐制作中...',
    READY_FOR_RECEIPT: '出餐已完成，等待配送或取餐',
    RECEIVED: '订单已确认收货',
    COMPLETED: '订单已全部完成',
    CANCELLED: '订单已取消交易',
    REFUNDED: '订单已退款终结',
  }
  return map[order.status] || '订单状态流转中'
}

const getStatusWorkflowSubhead = (order) => {
  if (order.status === 'REFUNDED' || ['SUCCESS', 'REFUNDED'].includes(order.refundStatus)) return isZeroAmountRefund('REFUNDED', order.totalAmount) ? refundStatusHint('REFUNDED', order.totalAmount) : '退款已到账，可查看退款记录与订单冻结费用。'
  if (hasRefundState(order.refundStatus)) return '买家已提交退款申请，请根据备餐进度进行审批或协商。'
  const hint = fulfillmentHint(order)
  if (hint) return hint
  const map = {
    PENDING_PAYMENT: '买家尚未付款，支付成功后系统将自动提醒您接单。',
    PAID: '请核对菜品与买家特殊备注，点击下方“立即接单”开始备餐。',
    ACCEPTED: '备餐完成后请及时点击“完成出餐”，以便通知配送员与买家。',
    READY_FOR_RECEIPT: '餐品已出餐，请妥善打包并交付配送。',
    RECEIVED: '买家已成功收到餐品，交易即将自动入账结算。',
    COMPLETED: '交易已顺利完成，款项已计入商家收益。',
    CANCELLED: '该订单已关闭或超时取消，无需备餐制作。',
    REFUNDED: '款项已原路退回买家账户。',
  }
  return map[order.status] || ''
}

const paymentStatusType = (status) => {
  if (status === 'PENDING_PAYMENT') return 'warning'
  if (status === 'CANCELLED') return 'info'
  return 'success'
}

const paymentStatusText = (status) => {
  if (status === 'PENDING_PAYMENT') return '未支付'
  if (status === 'CANCELLED') return '已取消'
  return '已完成支付'
}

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
</script>

<style scoped lang="scss">
.merchant-order-detail {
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

  .action-btn-primary {
    background: var(--brand-gradient);
    border: none;
    font-weight: 600;
    box-shadow: var(--shadow-brand);
  }
  .action-btn-success {
    font-weight: 600;
  }
}

/* 1. 顶部工作流状态指示卡片 */
.workflow-card {
  background: var(--surface);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg, 14px);
  padding: 20px 24px;
  margin-bottom: 20px;
  box-shadow: var(--shadow-1);
}

.workflow-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding-bottom: 18px;
  border-bottom: 1px solid var(--border-subtle);
}

.workflow-status-info {
  display: flex;
  align-items: center;
  gap: 12px;
}

.workflow-pulse {
  width: 12px;
  height: 12px;
  border-radius: 50%;
  flex-shrink: 0;
  background: var(--brand-500);
  box-shadow: 0 0 0 3px color-mix(in srgb, var(--brand-500) 25%, transparent);

  &.is-urgent {
    background: var(--danger);
    box-shadow: 0 0 0 4px color-mix(in srgb, var(--danger) 30%, transparent);
  }
  &.is-processing {
    background: var(--brand-500);
    box-shadow: 0 0 0 4px color-mix(in srgb, var(--brand-500) 25%, transparent);
  }
  &.is-success {
    background: var(--success);
    box-shadow: 0 0 0 3px color-mix(in srgb, var(--success) 20%, transparent);
  }
  &.is-muted {
    background: var(--gray-400);
    box-shadow: none;
  }
}


.workflow-title-wrap {
  display: flex;
  flex-direction: column;
  gap: 2px;

  strong {
    font-size: 16px;
    font-weight: 800;
    color: var(--gray-900);
  }
  small {
    font-size: 13px;
    color: var(--text-secondary);
  }
}

.workflow-quick-actions {
  display: flex;
  align-items: center;
  gap: 10px;

  .quick-action-btn {
    height: 38px;
    padding: 0 20px;
    font-weight: 700;
    font-size: 13.5px;
  }
}

.workflow-steps-wrap {
  padding-top: 18px;
}

:deep(.custom-steps) {
  .el-step__title {
    font-size: 13px;
    font-weight: 600;
  }
  .el-step__description {
    font-size: 11px;
    color: var(--text-secondary);
  }
}

/* 2. 双栏布局 */
.order-main-layout {
  display: grid;
  grid-template-columns: 1fr 380px;
  gap: 20px;
  align-items: start;
}

.layout-left,
.layout-right {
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

  &.remark-icon {
    background: var(--status-warning-soft);
    color: var(--text-brand);
  }
  &.refund-icon {
    background: var(--status-danger-soft);
    color: var(--text-danger);
  }
}

.count-pill {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-brand);
  background: var(--brand-50);
  padding: 2px 10px;
  border-radius: var(--radius-full, 999px);
}

/* 出餐菜品清单列表 */
.dishes-list {
  display: flex;
  flex-direction: column;
  gap: 0;
  border-top: 1px solid var(--border-subtle);
}

.dish-item-row {
  display: flex;
  align-items: center;
  gap: 14px;
  padding: 14px 0;
  border-bottom: 1px solid var(--border-subtle);

  &:last-child {
    border-bottom: none;
  }
}

.dish-avatar {
  width: 40px;
  height: 40px;
  border-radius: var(--radius-md, 8px);
  background: var(--surface-strong);
  color: var(--text-brand);
  font-weight: 800;
  display: grid;
  place-items: center;
  font-size: 16px;
  flex-shrink: 0;
}

.dish-info {
  flex: 1;
  min-width: 0;

  .dish-name {
    font-size: 14px;
    font-weight: 700;
    color: var(--gray-900);
  }

  .dish-tags {
    margin-top: 4px;
  }
}

.spec-badge {
  display: inline-block;
  padding: 1px 8px;
  background: var(--surface-soft);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-full, 999px);
  font-size: 11.5px;
  color: var(--gray-700);
}

.dish-price {
  width: 80px;
  text-align: right;
  font-size: 13.5px;
  color: var(--text-secondary);
}

.dish-qty {
  width: 70px;
  text-align: center;

  .qty-highlight {
    font-size: 16px;
    font-weight: 800;
    color: var(--text-brand);
    background: var(--brand-50);
    padding: 2px 8px;
    border-radius: var(--radius-sm, 6px);
  }
}

.dish-amount {
  width: 90px;
  text-align: right;
  font-size: 14.5px;
  font-weight: 700;
  color: var(--gray-900);
}

/* 结算汇总区 */
.settlement-summary {
  margin-top: 14px;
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

/* 售后退款卡片 */
.refund-card {
  border-color: color-mix(in srgb, var(--warning) 35%, var(--border-default));
  background: var(--status-warning-soft);

  .refund-title {
    color: var(--text-brand);
  }
}

.refund-body {
  display: flex;
  flex-direction: column;
  gap: 8px;
  font-size: 13px;
}

.refund-info-item {
  display: flex;
  align-items: baseline;
  gap: 8px;

  .info-label {
    color: var(--text-secondary);
    flex-shrink: 0;
  }

  .info-text {
    color: var(--text-primary);

    &.reason-text {
      font-weight: 600;
      color: var(--gray-900);
    }
    &.reject-text {
      color: var(--text-danger);
    }
  }
}

.refund-action-bar {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid color-mix(in srgb, var(--warning) 20%, transparent);
  display: flex;
  gap: 12px;
}

/* 买家备注专区（重点高亮） */
.remark-card {
  &.has-remark {
    border-color: color-mix(in srgb, var(--warning) 40%, var(--border-default));
    background: var(--status-warning-soft);
  }
}

.urgent-pill {
  font-size: 11px;
  font-weight: 700;
  color: var(--text-brand);
  background: color-mix(in srgb, var(--warning) 15%, transparent);
  padding: 1px 7px;
  border-radius: var(--radius-full, 999px);
}

.remark-content {
  .remark-highlight {
    margin: 0;
    font-size: 14.5px;
    font-weight: 700;
    color: var(--gray-900);
    line-height: 1.6;
    overflow-wrap: anywhere;
  }

  .remark-empty {
    margin: 0;
    font-size: 13px;
    color: var(--text-secondary);
  }
}

/* 键值对列表（配送信息 & 基础信息） */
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

.status-dot {
  display: inline-block;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  margin-right: 5px;

  &.success { background: var(--success); }
  &.warning { background: var(--warning); }
  &.info { background: var(--gray-400); }
}

@media (max-width: 960px) {
  .order-main-layout {
    grid-template-columns: 1fr;
  }
  .workflow-header {
    flex-direction: column;
    align-items: flex-start;
  }
}

.header-actions { flex-wrap: wrap; }
.workflow-steps-wrap { overflow-x: auto; }
.workflow-steps-wrap :deep(.el-steps) { min-width: 480px; }
.workflow-title-wrap, .dish-info, .layout-left, .layout-right { min-width: 0; }
.dish-name, .dish-tags, .summary-row .value, .item-val { overflow-wrap: anywhere; }
@media (max-width: 640px) {
  .header-actions { width: 100%; }
  .header-actions .el-button { flex: 1 1 120px; }
  .dish-item-row { display: grid; grid-template-columns: minmax(0,1fr) auto; gap: 8px; }
  .dish-avatar { display: none; }
  .dish-info { grid-column: 1 / -1; }
  .dish-price { grid-column: 1; }
  .dish-qty { grid-column: 2; grid-row: 2; }
  .dish-amount { grid-column: 1 / -1; text-align: right; }
  .panel-header { flex-wrap: wrap; gap: 8px; }
}
</style>
