<template>
  <div class="seckill-center-page portal-container aux-polish">
    <div class="page-title">
      <div class="title-left">
        <h1>限时秒杀</h1>
        <p class="page-subtitle">平台审核通过的爆款菜品，限量开抢，先到先得。</p>
      </div>
      <div class="title-right">
        <span class="flash-badge">
          <span class="flash-dot" aria-hidden="true" />
          <el-icon><AlarmClock /></el-icon>
          限时抢购
        </span>
        <el-button round :loading="loading" @click="loadActivities">
          <el-icon class="refresh-icon"><Refresh /></el-icon>
          刷新活动
        </el-button>
      </div>
    </div>

    <section class="filter-bar">
      <el-input
        v-model="query.merchantName"
        clearable
        maxlength="100"
        placeholder="按商家名称筛选"
        aria-label="商家名称"
        class="merchant-filter"
        @clear="handleFilterChange"
        @keyup.enter="handleFilterChange"
      >
        <template #prefix>
          <el-icon><Search /></el-icon>
        </template>
      </el-input>
      <el-button @click="handleFilterChange">筛选</el-button>
      <el-button text @click="clearFilter">查看全部</el-button>
    </section>

    <section
      v-if="!userStore.isGuest"
      class="delivery-panel"
      aria-labelledby="delivery-address-title"
    >
      <div class="delivery-heading">
        <span class="delivery-icon" aria-hidden="true">
          <el-icon><Location /></el-icon>
        </span>
        <div>
          <h2 id="delivery-address-title">本次秒杀送到</h2>
          <p>抢购成功后将直接生成待支付订单</p>
        </div>
      </div>

      <div v-if="addressLoading" class="address-state" aria-live="polite">
        <el-skeleton animated :rows="1" />
      </div>
      <div v-else-if="addressError" class="address-state address-error" role="alert">
        <span>{{ addressError }}</span>
        <el-button type="danger" plain @click="loadAddresses">重试</el-button>
      </div>
      <div v-else-if="addressList.length === 0" class="address-state address-empty">
        <span>还没有收货地址，请先添加后再参与秒杀。</span>
        <el-button type="primary" plain @click="router.push('/app/address/add')">
          添加地址
        </el-button>
      </div>
      <el-select
        v-else
        v-model="selectedAddressId"
        class="address-select"
        filterable
        placeholder="请选择收货地址"
        aria-label="收货地址"
      >
        <el-option
          v-for="address in addressList"
          :key="address.id"
          :label="formatAddressOption(address)"
          :value="address.id"
        />
      </el-select>
    </section>

    <AsyncState v-if="loading || loadError" :loading="loading" :error="loadError" title="秒杀活动加载失败" @retry="loadActivities" />
    <el-empty v-else-if="activities.length === 0" description="暂无可参与的秒杀活动" />
    <div v-else v-loading="loading" class="activity-grid">
      <SeckillActivityCard
        v-for="activity in activities"
        :key="activity.id"
        :activity="activity"
        :busy="busyActivityIds.has(activity.id)"
        :purchase-disabled="purchaseDisabled"
        @purchase="handlePurchase"
      />
    </div>

    <SeckillResultDialog
      v-model="resultVisible"
      :state="polling.state"
      @close="handleResultClose"
      @retry="handleRetry"
      @pay="handleResultPay"
      @view-order="handleViewOrder"
    />

    <PayDialog
      v-model="payDialogVisible"
      :order="selectedPayOrder"
      :abandonable="selectedPayOrder?.sourceType === 'SECKILL'"
      :abandoning="abandoning"
      @success="handlePaymentSuccess"
      @abandon="handleAbandonPurchase"
    />
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getAddressList } from '@/api/address'
import { cancelOrder, getOrderDetail } from '@/api/order'
import { getVisibleSeckillActivities, startSeckill, getSeckillResult } from '@/api/seckill'
import { useUserStore } from '@/stores/user'
import { PENDING_RESULT_KEY, useSeckillPolling } from '@/composables/useSeckillPolling'
import { buildDeliverySnapshot, buildFullAddress, extractRecords } from '@/utils/microserviceAdapter'
import PayDialog from '@/components/business/PayDialog.vue'
import AsyncState from '@/components/common/AsyncState.vue'
import SeckillActivityCard from '@/components/seckill/SeckillActivityCard.vue'
import SeckillResultDialog from '@/components/seckill/SeckillResultDialog.vue'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const query = reactive({
  merchantName: route.query.merchantName || '',
  current: 1,
  size: 20
})
const activities = ref([])
const loading = ref(true)
const loadError = ref('')
const addressList = ref([])
const selectedAddressId = ref(null)
const addressLoading = ref(!userStore.isGuest)
const addressError = ref('')
const resultVisible = ref(false)
const payDialogVisible = ref(false)
const selectedPayOrder = ref(null)
const abandoning = ref(false)
const busyActivityIds = ref(new Set())
const pendingResultStorageKey = userStore.userInfo?.id
  ? `${PENDING_RESULT_KEY}:${userStore.userInfo.id}`
  : null
const polling = useSeckillPolling(getSeckillResult, { storageKey: pendingResultStorageKey })
let payDetailRequestId = 0

const selectedAddress = computed(() => addressList.value.find(
  address => address.id === selectedAddressId.value
) || null)
const purchaseDisabled = computed(() => !userStore.isGuest && !selectedAddress.value)

const normalizeActivities = data => {
  if (Array.isArray(data?.records)) return data.records
  if (Array.isArray(data)) return data
  return []
}

const loadActivities = async () => {
  loading.value = true
  loadError.value = ''
  try {
    const params = {
      current: query.current,
      size: query.size,
      merchantName: query.merchantName.trim() || undefined
    }
    const response = await getVisibleSeckillActivities(params)
    if (response.code !== 200) throw new Error(response.message || '秒杀活动加载失败')
    activities.value = normalizeActivities(response.data)
  } catch (error) {
    loadError.value = error.message || '秒杀活动暂不可用，请重新加载'
    ElMessage.error(error.message || '秒杀活动加载失败')
  } finally {
    loading.value = false
  }
}

const loadAddresses = async () => {
  if (userStore.isGuest) return
  addressLoading.value = true
  addressError.value = ''
  try {
    const response = await getAddressList({ current: 1, size: 100 })
    if (response.code !== 200) throw new Error(response.message || '收货地址加载失败')
    addressList.value = extractRecords(response.data)
    const defaultAddress = addressList.value.find(item => Number(item.isDefault) === 1)
    selectedAddressId.value = defaultAddress?.id ?? addressList.value[0]?.id ?? null
  } catch (error) {
    addressList.value = []
    selectedAddressId.value = null
    addressError.value = error.message || '收货地址加载失败'
  } finally {
    addressLoading.value = false
  }
}

const formatAddressOption = address => {
  const contact = [address.contactName, address.contactPhone].filter(Boolean).join(' ')
  const fullAddress = buildFullAddress(address)
  return [contact, fullAddress].filter(Boolean).join(' · ')
}

const handleFilterChange = () => {
  query.current = 1
  loadActivities()
}

const clearFilter = () => {
  query.merchantName = ''
  handleFilterChange()
}

const handlePurchase = async activity => {
  if (userStore.isGuest) {
    ElMessage.warning('请先登录再参与秒杀')
    router.push(`/auth/login?redirect=${encodeURIComponent(route.fullPath)}`)
    return
  }
  payDetailRequestId += 1
  let deliverySnapshot
  try {
    deliverySnapshot = buildDeliverySnapshot(selectedAddress.value)
  } catch (error) {
    ElMessage.warning(error.message || '请选择收货地址')
    return
  }
  busyActivityIds.value = new Set([...busyActivityIds.value, activity.id])
  try {
    const response = await startSeckill(activity.id, deliverySnapshot)
    resultVisible.value = true
    await polling.start(response.data.seckillNo)
  } catch (error) {
    if (error.status === 429) ElMessage.warning(error.message || '抢购火爆，请稍后重试')
    else if (error.status === 409) ElMessage.warning(error.message || '活动状态已变化，请刷新后重试')
    else ElMessage.error(error.message || '抢购失败')
  } finally {
    const next = new Set(busyActivityIds.value)
    next.delete(activity.id)
    busyActivityIds.value = next
  }
}

const handleResultClose = () => {
  payDetailRequestId += 1
  resultVisible.value = false
  polling.stop()
}

const handleRetry = () => polling.start(
  polling.state.seckillNo,
  { mode: polling.state.mode }
)

const handleResultPay = async orderId => {
  const requestId = ++payDetailRequestId
  try {
    const response = await getOrderDetail(orderId)
    if (requestId !== payDetailRequestId
        || !resultVisible.value
        || String(polling.state.orderId) !== String(orderId)) {
      return
    }
    selectedPayOrder.value = response.data || null
    if (String(selectedPayOrder.value?.id) !== String(orderId)) {
      throw new Error('订单详情暂不可用')
    }
    payDialogVisible.value = true
  } catch (error) {
    if (requestId !== payDetailRequestId || !resultVisible.value) return
    ElMessage.error(error.message || '订单详情加载失败')
  }
}

const goToOrderDetail = orderId => {
  payDetailRequestId += 1
  resultVisible.value = false
  payDialogVisible.value = false
  polling.stop()
  router.push(`/app/orders/${orderId}`)
}

const handleViewOrder = orderId => goToOrderDetail(orderId)

const handlePaymentSuccess = ({ order } = {}) => {
  const orderId = order?.id || selectedPayOrder.value?.id
  if (orderId) goToOrderDetail(orderId)
}

const handleAbandonPurchase = async order => {
  if (abandoning.value || !order?.id) return
  const seckillNo = polling.state.seckillNo
  if (!seckillNo) {
    ElMessage.error('秒杀单号缺失，请前往订单详情取消')
    return
  }

  try {
    await ElMessageBox.confirm(
      '放弃后订单会立即取消并释放库存。首次放弃可在 30 秒后重新抢购；再次放弃后，本场活动不能再次参与。',
      '确认放弃抢购？',
      {
        confirmButtonText: '确认放弃',
        cancelButtonText: '继续支付',
        type: 'warning',
        distinguishCancelAndClose: true
      }
    )
  } catch (action) {
    if (action !== 'cancel' && action !== 'close') {
      ElMessage.error(action?.message || '操作失败')
    }
    return
  }

  abandoning.value = true
  try {
    const response = await cancelOrder(order.id)
    payDialogVisible.value = false
    resultVisible.value = true
    ElMessage.success(response.message || '订单已取消，正在释放秒杀库存')
    await polling.start(seckillNo, { mode: 'cancellation' })
  } catch (error) {
    // 取消响应丢失时，以原订单事实恢复结果，避免停留在过时的支付状态。
    let cancelled = false
    try {
      const response = await getOrderDetail(order.id)
      cancelled = String(response.data?.id) === String(order.id)
        && response.data?.status === 'CANCELLED'
    } catch {
      // 查询同样失败时保留原订单，供用户继续查询或重试。
    }
    if (cancelled) {
      payDialogVisible.value = false
      resultVisible.value = true
      ElMessage.success('订单已取消，正在确认秒杀库存释放')
      await polling.start(seckillNo, { mode: 'cancellation' })
    } else {
      ElMessage.error(error.code === 'ECONNABORTED'
        ? '放弃结果尚未确认，请查看原订单或稍后重试'
        : (error.message || '放弃抢购失败，请稍后重试'))
    }
  } finally {
    abandoning.value = false
  }
}

watch(
  () => polling.state.status,
  status => {
    if (status === 'CANCELLED') loadActivities()
  }
)

onMounted(async () => {
  window.localStorage.removeItem(PENDING_RESULT_KEY)
  await Promise.all([loadActivities(), loadAddresses()])
  const saved = await polling.resume()
  if (saved) resultVisible.value = true
})
</script>

<style scoped lang="scss">
.seckill-center-page {
  padding-top: 32px;
  padding-bottom: 56px;
}

.page-title {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 20px;

  h1 {
    margin: 0;
    font-size: 24px;
    font-weight: 800;
    color: var(--gray-900);
  }
}

.page-subtitle {
  margin: 6px 0 0;
  font-size: 13.5px;
  color: var(--text-secondary);
}

.title-right {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-shrink: 0;
}

.flash-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 7px 14px;
  border-radius: var(--radius-full);
  background: color-mix(in srgb, var(--danger) 12%, transparent);
  color: var(--text-primary);
  font-size: 13px;
  font-weight: 700;
}

.flash-dot {
  width: 6px;
  height: 6px;
  border-radius: var(--radius-full);
  background: var(--danger);
}

.refresh-icon {
  margin-right: 4px;
}

.filter-bar {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 20px;
  padding: 12px 16px;
  background: var(--surface);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);

  :deep(.el-button) {
    min-height: 44px;
  }
}

.merchant-filter {
  max-width: 260px;
}

.delivery-panel {
  display: grid;
  grid-template-columns: minmax(220px, 0.7fr) minmax(280px, 1.3fr);
  align-items: center;
  gap: 20px;
  margin-bottom: 20px;
  padding: 16px 18px;
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);
  background: var(--surface-soft);
}

.delivery-heading {
  display: flex;
  align-items: center;
  gap: 12px;

  h2 {
    margin: 0;
    color: var(--gray-900);
    font-size: 15px;
    font-weight: 800;
  }

  p {
    margin: 3px 0 0;
    color: var(--text-secondary);
    font-size: 12px;
  }
}

.delivery-icon {
  width: 42px;
  height: 42px;
  flex-shrink: 0;
  display: grid;
  place-items: center;
  border-radius: var(--radius-md);
  border: 1px solid var(--border-default);
  background: var(--surface-strong);
  color: var(--text-secondary);
  font-size: 20px;
}

.address-state {
  min-width: 0;
  min-height: 44px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  color: var(--text-secondary);
  font-size: 13px;

  :deep(.el-button) {
    min-height: 44px;
    flex-shrink: 0;
  }

  :deep(.el-skeleton) {
    width: 100%;
  }
}

.address-error {
  color: var(--text-danger);
}

.address-select {
  width: 100%;

  :deep(.el-select__wrapper) {
    min-height: 44px;
  }
}

.activity-grid {
  min-height: 180px;
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(264px, 1fr));
  gap: 16px;
}

@media (max-width: 640px) {
  .seckill-center-page {
    padding-top: 24px;
    padding-bottom: 40px;
  }

  .page-title,
  .filter-bar,
  .delivery-panel {
    flex-direction: column;
    align-items: stretch;
  }

  .delivery-panel {
    display: flex;
    gap: 14px;
  }

  .address-state {
    align-items: stretch;
    flex-direction: column;
  }

  .title-right {
    justify-content: space-between;
    width: 100%;
  }

  .merchant-filter {
    max-width: none;
  }

  .filter-bar :deep(.el-button) {
    width: 100%;
    margin-left: 0;
  }

  .filter-bar :deep(.el-input__inner) {
    font-size: 16px;
  }
}
</style>
