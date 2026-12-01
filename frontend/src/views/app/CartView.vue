<template>
  <div class="cart-page portal-container">
    <div class="page-title">
      <h1>购物车</h1>
      <el-button
        v-if="cartList.length"
        text
        type="danger"
        :icon="Delete"
        @click="handleClearCart"
      >
        清空购物车
      </el-button>
    </div>

    <AsyncState v-if="initializingCart || loadError" :loading="initializingCart" :error="loadError" title="购物车暂不可用" loading-text="购物车加载中" @retry="loadCart" />

    <el-empty v-else-if="!cartList.length" description="购物车空空如也，去逛逛吧">
      <el-button type="primary" @click="router.push('/app/merchants')">去点餐</el-button>
    </el-empty>

    <template v-else>
      <!-- 跨商家提示：后端仅支持整车单商家结算 -->
      <el-alert
        v-if="groupedCart.length > 1"
        type="warning"
        show-icon
        :closable="false"
        class="multi-merchant-alert"
      >
        暂不支持跨商家下单：当前购物车包含 {{ groupedCart.length }} 家店铺的商品，
        请先移除其他店铺的商品，再进行结算。
      </el-alert>

      <!-- 商品分组 -->
      <div v-for="group in groupedCart" :key="group.merchantId" class="cart-group">
        <div class="group-head">
          <el-icon><Shop /></el-icon>
          <span class="shop-name">{{ group.shopName }}</span>
          <span class="group-subtotal">小计 ¥{{ group.subtotal }}</span>
        </div>

        <div v-for="item in group.items" :key="item.id" class="cart-row">
          <div class="row-main">
            <div class="dish-name">{{ item.dishName }}</div>
            <div v-if="item.dishTags" class="dish-tags">{{ item.dishTags }}</div>
          </div>
          <div class="row-price">单价 ¥{{ item.price }}</div>
          <el-input-number
            :model-value="item.quantity"
            :min="1"
            :max="item.stock || 99"
            :aria-label="`${item.dishName}数量`"
            @change="(val) => changeQuantity(item, val)"
          />
          <div class="row-subtotal">¥{{ (Number(item.price) * item.quantity).toFixed(2) }}</div>
          <el-button
            text
            type="danger"
            :icon="Delete"
            :aria-label="`移除${item.dishName}`"
            @click="handleDeleteItem(item.id)"
          />
        </div>
      </div>

      <div v-if="pricingV2Enabled && pickupEnabled" class="panel">
        <h3>履约方式</h3>
        <el-radio-group v-model="fulfillmentMode"><el-radio value="DELIVERY">商家配送</el-radio><el-radio value="PICKUP">到店自提</el-radio></el-radio-group>
      </div>
      <div v-if="fulfillmentMode === 'PICKUP'" class="panel">
        <h3>自提联系人</h3>
        <el-input v-model.trim="pickupContact.contactName" maxlength="50" placeholder="联系人姓名" aria-label="自提联系人" />
        <el-input v-model.trim="pickupContact.contactPhone" maxlength="11" placeholder="联系电话" aria-label="自提手机号" />
        <p>出餐后在订单详情查看自提码，到店核销取餐。</p>
      </div>
      <!-- 收货地址 -->
      <div v-if="fulfillmentMode === 'DELIVERY'" class="panel">
        <div class="panel-head">
          <h3><el-icon><Location /></el-icon> 收货地址</h3>
          <el-button text type="primary" :icon="Plus" @click="addressDialogVisible = true">
            新增地址
          </el-button>
        </div>

        <el-empty
          v-if="!addressList.length"
          :image-size="60"
          description="还没有收货地址，请先新增"
        />
        <el-radio-group v-else v-model="selectedAddressId" class="address-list">
          <el-radio
            v-for="addr in addressList"
            :key="addr.id"
            :value="addr.id"
            border
            class="address-radio"
          >
            <div class="addr-line">
              <span class="addr-contact">{{ addr.contactName }} {{ addr.contactPhone }}</span>
              <el-tag v-if="addr.isDefault" size="small" type="warning" effect="plain">默认</el-tag>
            </div>
            <div class="addr-detail">{{ buildFullAddress(addr) }}</div>
            <div v-if="pricingV2Enabled && !addr.serviceAreaCode" class="addr-detail">
              配送区域待补录 <el-button text size="small" @click.stop="router.push(`/app/address/edit/${addr.id}`)">编辑地址</el-button>
            </div>
          </el-radio>
        </el-radio-group>
      </div>

      <!-- 结算栏 -->
      <div class="checkout-bar">
        <div class="coupon-select">
          <span class="coupon-label"><el-icon><Ticket /></el-icon> 优惠券</span>
          <el-select
            v-model="selectedCouponId"
            aria-label="选择结算优惠券"
            :placeholder="availableCoupons.length ? '不使用优惠券' : '暂无可用优惠券'"
            :disabled="!availableCoupons.length"
            clearable
            style="width: 240px"
          >
            <el-option
              v-for="coupon in availableCoupons"
              :key="coupon.id"
              :value="coupon.id"
              :label="couponLabel(coupon)"
            />
          </el-select>
        </div>

        <div v-if="!pricingV2Enabled" class="summary">
          <div class="summary-line">
            <span>合计 ¥{{ totalAmount }}</span>
            <span v-if="discountAmount > 0" class="discount">已优惠 ¥{{ discountAmount.toFixed(2) }}</span>
          </div>
          <div class="payable">
            应付 <span class="payable-amount">¥{{ payableAmount }}</span>
          </div>
        </div>
        <div v-else class="summary">
          <div class="summary-line">商品参考金额 ¥{{ totalAmount }}</div>
          <div class="payable">优惠、包装费和配送费在确认页展示</div>
        </div>

        <el-button
          type="primary"
          size="large"
          class="checkout-btn"
          :aria-describedby="!canCheckout ? 'checkout-requirement' : undefined"
          :disabled="!canCheckout"
          :loading="submitting || quoting"
          @click="handleCheckout"
        >
          {{ groupedCart.length > 1 ? '请先移除其他店铺商品' : pricingV2Enabled ? '查看报价并确认' : '立即结算' }}
        </el-button>
        <span v-if="!canCheckout" id="checkout-requirement" class="checkout-requirement">{{ groupedCart.length > 1 ? '请保留一家店铺的商品后结算' : fulfillmentMode === 'DELIVERY' ? '请选择或新增收货地址后结算' : '请补全自提联系人与手机号' }}</span>
      </div>
    </template>

    <el-dialog v-model="quoteDialogVisible" :title="fulfillmentMode === 'PICKUP' ? '确认自提订单' : '确认配送订单'" width="min(560px, calc(100vw - 32px))"
      :close-on-click-modal="false" :close-on-press-escape="!submitting" :show-close="!submitting">
      <p v-if="confirmedQuote">{{ confirmedQuote.merchantName }} · {{ fulfillmentMode === 'PICKUP' ? '自提' : '配送' }}</p>
      <p v-if="fulfillmentMode === 'DELIVERY'">{{ buildFullAddress(addressList.find(item => item.id === selectedAddressId) || {}) }}</p>
      <p v-else>{{ pickupContact.contactName }} {{ pickupContact.contactPhone }} · 到店取餐</p>
      <el-alert v-if="quoteError" :title="quoteError" type="warning" :closable="false" show-icon />
      <template v-if="confirmedQuote">
        <div class="quote-items">
          <div v-for="item in confirmedQuote.items" :key="item.itemNo">
            <span>{{ item.name }} {{ item.skuName }} ×{{ item.quantity }}</span>
            <span>{{ moneyText(item.grossAmount) }}</span>
          </div>
        </div>
        <OrderChargeSummary :charges="confirmedQuote" />
        <p>报价截止：{{ new Date(confirmedQuote.expiresAt).toLocaleTimeString('zh-CN') }}。过期或规则变化需重新确认。</p>
        <el-alert v-if="!confirmedQuote.canCreate" :title="confirmedQuote.reason || '当前暂不可下单'" type="info" :closable="false" />
      </template>
      <template #footer>
        <div class="quote-footer">
        <el-button :disabled="submitting || quoting" @click="checkPendingOrder">查询上次下单结果</el-button>
        <el-button :disabled="submitting || quoting" @click="loadQuote">重新获取报价</el-button>
        <el-button type="primary" :loading="submitting" :disabled="!canConfirmCurrentQuote || quoting" @click="confirmQuotedOrder">
          确认金额并下单
        </el-button>
        </div>
      </template>
    </el-dialog>

    <!-- 新增地址弹窗 -->
    <AppDialog
      v-model="addressDialogVisible"
      title="新增收货地址"
      subtitle="请确保手机号码与详细门牌信息真实准确"
      :icon="Location"
      width="480px"
      :confirm-loading="savingAddress"
      confirm-text="保存地址"
      @confirm="handleSaveAddress"
    >
      <el-form :model="addressForm" label-width="80px">
        <el-form-item label="联系人">
          <el-input v-model.trim="addressForm.contactName" placeholder="收货人姓名" />
        </el-form-item>
        <el-form-item label="手机号">
          <el-input v-model.trim="addressForm.contactPhone" maxlength="11" placeholder="联系电话" />
        </el-form-item>
        <el-form-item label="省市区">
          <div class="region-row">
            <el-input v-model.trim="addressForm.province" placeholder="省" />
            <el-input v-model.trim="addressForm.city" placeholder="市" />
            <el-input v-model.trim="addressForm.district" placeholder="区" />
          </div>
        </el-form-item>
        <el-form-item label="配送区域">
          <el-input v-model.trim="addressForm.serviceAreaCode" maxlength="32" placeholder="填写门店提供的配送区域编号，可稍后补录" />
        </el-form-item>
        <el-form-item label="详细地址">
          <el-input
            v-model.trim="addressForm.detailAddress"
            type="textarea"
            :rows="2"
            placeholder="街道、楼牌号等"
          />
        </el-form-item>
        <el-form-item label="">
          <el-checkbox v-model="addressForm.isDefault" :true-value="1" :false-value="0">
            设为默认地址
          </el-checkbox>
        </el-form-item>
      </el-form>
    </AppDialog>
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import AppDialog from '@/components/common/AppDialog.vue'
import AsyncState from '@/components/common/AsyncState.vue'
import { Delete, Shop, Location, Plus, Ticket } from '@element-plus/icons-vue'
import { createOrder, getOrderCreateResult, createOrderQuote } from '@/api/order'
import OrderChargeSummary from '@/components/business/OrderChargeSummary.vue'
import { usesQuotedCheckout, quoteContext, canConfirmQuote, buildQuotedOrderPayload, moneyText } from '@/utils/orderQuote'
import { getAddressList, saveAddress } from '@/api/address'
import { getMyCoupons } from '@/api/coupon'
import { useCartStore } from '@/stores/cart'
import { parseTokenPayload } from '@/utils/auth'
import { isCouponUsable, getCouponDisplayStatus } from '@/utils/couponStatus'
import {
  clearPendingRequest,
  getOrCreatePendingRequest,
  getPendingRequest,
  isDefinitiveRequestFailure,
  isMissingRequestResult,
  PendingRequestConflictError
} from '@/utils/pendingRequestKey'
import {
  buildFullAddress,
  buildOrderCreatePayload,
  extractRecords
} from '@/utils/microserviceAdapter'

const router = useRouter()
const cartStore = useCartStore()
const ORDER_REQUEST_STORAGE_KEY = 'foodorder:order-create'

const submitting = ref(false)
const pricingV2Enabled = computed(() => usesQuotedCheckout(import.meta.env.VITE_ORDER_PRICING_V2_ENABLED,
  import.meta.env.VITE_ORDER_PRICING_V2_MERCHANT_IDS, checkoutMerchantId.value))
const fulfillmentMode = ref('DELIVERY')
const pickupContact = ref({ contactName: '', contactPhone: '' })
const pickupEnabled = computed(() => pricingV2Enabled.value && usesQuotedCheckout(import.meta.env.VITE_ORDER_PICKUP_ENABLED,
  import.meta.env.VITE_ORDER_PICKUP_MERCHANT_IDS, checkoutMerchantId.value))
const quotedContact = () => fulfillmentMode.value === 'PICKUP' ? pickupContact.value : addressList.value.find(item => item.id === selectedAddressId.value)
const quoteAddressId = computed(() => fulfillmentMode.value === 'PICKUP' ? null : selectedAddressId.value)
const quoting = ref(false)
const quoteDialogVisible = ref(false)
const confirmedQuote = ref(null)
const confirmedContext = ref(null)
const quoteError = ref('')
const currentTime = ref(Date.now())
let quoteClock
let quoteSequence = 0
const addressList = ref([])
const selectedAddressId = ref(null)
const myCoupons = ref([])
const selectedCouponId = ref(null)
const discountAmount = ref(0)

const addressDialogVisible = ref(false)
const savingAddress = ref(false)
const addressForm = ref({
  contactName: '',
  contactPhone: '',
  province: '',
  city: '',
  district: '',
  serviceAreaCode: '',
  detailAddress: '',
  isDefault: 0
})

const cartList = computed(() => cartStore.cartList)
const currentQuoteContext = computed(() => quoteContext(cartList.value, quoteAddressId.value, selectedCouponId.value, fulfillmentMode.value, fulfillmentMode.value === 'PICKUP' ? pickupContact.value : null))
const canConfirmCurrentQuote = computed(() => !submitting.value && canConfirmQuote(
  confirmedQuote.value, confirmedContext.value, currentQuoteContext.value, currentTime.value
))
watch(currentQuoteContext, () => {
  quoteSequence++
  confirmedQuote.value = null
  confirmedContext.value = null
  if (quoteDialogVisible.value) quoteError.value = '购物车、地址或优惠券已变化，请重新获取报价并确认'
})
const groupedCart = computed(() => cartStore.groupedCart)
const totalAmount = computed(() => cartStore.totalAmount)
const initializingCart = ref(true)
const loadError = ref('')

// 后端下单会消费整个购物车且要求单商家，结算商家即唯一分组
const checkoutMerchantId = computed(() =>
  groupedCart.value.length === 1 ? groupedCart.value[0].merchantId : null
)

const payableAmount = computed(() =>
  Math.max(Number(totalAmount.value) - discountAmount.value, 0).toFixed(2)
)

const isCouponUsableForOrder = (coupon) =>
  isCouponUsable(coupon, {
    orderAmount: Number(totalAmount.value),
    merchantId: checkoutMerchantId.value
  })

const availableCoupons = computed(() => myCoupons.value.filter(isCouponUsableForOrder))

const canCheckout = computed(
  () => groupedCart.value.length === 1 && (fulfillmentMode.value === 'PICKUP' ? !!pickupContact.value.contactName.trim() && /^1[3-9]\d{9}$/.test(pickupContact.value.contactPhone) : !!selectedAddressId.value) && cartList.value.length > 0
)
watch(pickupEnabled, enabled => { if (!enabled) fulfillmentMode.value = 'DELIVERY' })

function couponLabel(coupon) {
  const base =
    coupon.name ||
    (coupon.type === 'DISCOUNT' ? `${coupon.value}折券` : `立减${coupon.value}元券`)
  const threshold = Number(coupon.minAmount || 0)
  return threshold > 0 ? `${base}（满${threshold}元可用）` : base
}

function calculateCouponDiscount(coupon) {
  const total = Number(totalAmount.value)
  if (coupon.type === 'DISCOUNT') {
    const foldValue = Number(coupon.value)
    return parseFloat(((total * (100 - foldValue)) / 100).toFixed(2))
  }
  return Math.min(Number(coupon.value || 0), total)
}

function warnUnavailableCoupon(coupon) {
  if (!coupon) {
    ElMessage.warning('已选优惠券已失效，请重新选择')
    return
  }
  const displayStatus = getCouponDisplayStatus(coupon)
  if (displayStatus === 'EXPIRED') {
    ElMessage.warning('优惠券已过期或不在有效期内')
  } else if (displayStatus === 'NOT_STARTED') {
    ElMessage.warning('优惠券尚未开始使用')
  } else if (displayStatus === 'DISABLED') {
    ElMessage.warning('优惠券当前不可用')
  } else if (coupon.merchantId && String(coupon.merchantId) !== String(checkoutMerchantId.value)) {
    ElMessage.warning('该优惠券仅限指定商家使用')
  } else {
    ElMessage.warning(`订单金额未达到优惠券使用条件（满${coupon.minAmount || 0}元）`)
  }
}

function validateSelectedCoupon(showWarning = true) {
  const couponId = selectedCouponId.value
  if (!couponId) {
    discountAmount.value = 0
    return true
  }
  const coupon = myCoupons.value.find((c) => c.id === couponId)
  if (!isCouponUsableForOrder(coupon)) {
    selectedCouponId.value = null
    discountAmount.value = 0
    if (showWarning) warnUnavailableCoupon(coupon)
    return false
  }
  discountAmount.value = pricingV2Enabled.value ? 0 : calculateCouponDiscount(coupon)
  return true
}

watch([selectedCouponId, totalAmount, checkoutMerchantId, myCoupons], () => {
  validateSelectedCoupon()
})

async function loadCart() {
  initializingCart.value = true
  loadError.value = ''
  try {
    const result = await cartStore.fetchCartList()
    if (result?.code !== 200) throw new Error(result?.message || '加载购物车失败')
  } catch (error) {
    loadError.value = error.message || '加载购物车失败，请重新加载'
    ElMessage.error(error.message || '加载购物车失败')
  } finally {
    initializingCart.value = false
  }
}

async function loadAddresses() {
  try {
    const res = await getAddressList({ current: 1, size: 100 })
    if (res.code === 200) {
      addressList.value = extractRecords(res.data)
      const defaultAddress = addressList.value.find((item) => item.isDefault)
      selectedAddressId.value = defaultAddress?.id || addressList.value[0]?.id || null
    }
  } catch (error) {
    addressList.value = []
  }
}

async function loadCoupons() {
  try {
    const res = await getMyCoupons({ status: 'UNUSED', current: 1, size: 100 })
    if (res.code === 200) {
      myCoupons.value = extractRecords(res.data)
    }
  } catch (e) {
    myCoupons.value = []
  }
}

async function changeQuantity(item, quantity) {
  if (!quantity || quantity < 1) return
  if (item.stock && quantity > item.stock) {
    ElMessage.error('数量不能超过库存')
    return
  }
  try {
    await cartStore.updateItemQuantity(item, quantity)
  } catch (error) {
    ElMessage.error(error.message || '更新失败')
  }
}

async function handleDeleteItem(id) {
  try {
    const res = await cartStore.removeItem(id)
    ElMessage.success(res.message || '已移除')
  } catch (error) {
    ElMessage.error(error.message || '删除失败')
  }
}

async function handleClearCart() {
  try {
    await ElMessageBox.confirm('确定要清空购物车吗？', '清空购物车', {
      confirmButtonText: '清空',
      cancelButtonText: '取消',
      type: 'warning'
    })
    const res = await cartStore.clearAll()
    ElMessage.success(res.message || '已清空')
  } catch (error) {
    if (error !== 'cancel') {
      ElMessage.error(error.message || '清空失败')
    }
  }
}

async function handleSaveAddress() {
  const form = addressForm.value
  if (!form.contactName || !form.contactPhone || !form.detailAddress) {
    ElMessage.warning('请填写联系人、手机号和详细地址')
    return
  }
  if (form.serviceAreaCode && !/^[A-Z0-9][A-Z0-9_-]{0,31}$/.test(form.serviceAreaCode)) {
    ElMessage.warning('配送区域编号需为大写字母、数字、下划线或短横线，最多32位')
    return
  }
  savingAddress.value = true
  try {
    const res = await saveAddress(form)
    ElMessage.success(res.message || '地址已保存')
    addressDialogVisible.value = false
    addressForm.value = {
      contactName: '',
      contactPhone: '',
      province: '',
      city: '',
      district: '',
      serviceAreaCode: '',
      detailAddress: '',
      isDefault: 0
    }
    await loadAddresses()
  } catch (error) {
    ElMessage.error(error.message || '保存失败')
  } finally {
    savingAddress.value = false
  }
}

async function handleCheckout() {
  if (submitting.value || quoting.value) return
  if (groupedCart.value.length !== 1) {
    ElMessage.warning('暂不支持跨商家下单，请先移除其他店铺的商品')
    return
  }
  if (fulfillmentMode.value === 'DELIVERY' && !selectedAddressId.value) {
    ElMessage.warning('请先选择或新增收货地址')
    return
  }
  if (!validateSelectedCoupon()) return

  if (pricingV2Enabled.value) {
    quoting.value = true
    try {
      const recovery = await recoverPendingOrder()
      if (recovery.state === 'RECOVERED') return
      if (recovery.state === 'PENDING' || recovery.state === 'MISSING') {
        ElMessage.warning('上次下单结果尚未确认，请先查询或重试原请求')
        return
      }
      quoteDialogVisible.value = true
    } finally { quoting.value = false }
    await loadQuote()
    return
  }

  const selectedAddress = addressList.value.find((item) => item.id === selectedAddressId.value)
  const couponId = selectedCouponId.value || null
  const payload = buildOrderCreatePayload(selectedAddress, '用户提交订单', couponId)
  const recovery = await recoverPendingOrder()
  if (recovery.state === 'RECOVERED') return
  if (recovery.state === 'PENDING') {
    ElMessage.warning('上次下单结果仍在确认中，请稍后重试')
    return
  }

  const requestPayload = { userId: parseTokenPayload()?.userId || null, payload }
  let requestKey
  try {
    requestKey = await getOrCreatePendingRequest(
      ORDER_REQUEST_STORAGE_KEY,
      requestPayload,
      { prefix: 'order-create' }
    )
  } catch (error) {
    const message = error instanceof PendingRequestConflictError || error.code === 'PENDING_REQUEST_UNAVAILABLE'
      ? error.message
      : '上次下单结果尚未确认，请稍后重试'
    ElMessage.warning(message)
    return
  }
  submitting.value = true
  try {
    const res = await createOrder(payload, requestKey)
    clearPendingRequest(ORDER_REQUEST_STORAGE_KEY, requestKey)
    ElMessage.success(res.message || '下单成功')
    await cartStore.fetchCartList().catch(() => {})
    router.push('/app/orders')
  } catch (error) {
    if (isDefinitiveRequestFailure(error)) {
      clearPendingRequest(ORDER_REQUEST_STORAGE_KEY, requestKey)
    }
    ElMessage.error(error.message || '下单失败')
  } finally {
    submitting.value = false
  }
}

async function loadQuote() {
  if (submitting.value || quoting.value) return
  if (getPendingRequest(ORDER_REQUEST_STORAGE_KEY)) {
    await checkPendingOrder()
    return
  }
  const context = currentQuoteContext.value
  const sequence = ++quoteSequence
  confirmedQuote.value = null
  quoteError.value = ''
  quoting.value = true
  try {
    const res = await createOrderQuote({ fulfillmentMode: fulfillmentMode.value, addressId: quoteAddressId.value, couponId: selectedCouponId.value || null })
    if (sequence !== quoteSequence || context !== currentQuoteContext.value) return
    confirmedQuote.value = res.data
    confirmedContext.value = context
    currentTime.value = Date.now()
  } catch (error) {
    if (sequence === quoteSequence) quoteError.value = error.message || '报价获取失败，请重试'
  } finally { quoting.value = false }
}

async function checkPendingOrder() {
  if (submitting.value || quoting.value) return
  submitting.value = true
  try {
    const recovery = await recoverPendingOrder()
    if (recovery.state === 'RECOVERED') { quoteDialogVisible.value = false; return }
    quoteError.value = recovery.state === 'PENDING' || recovery.state === 'MISSING'
      ? '上次下单结果尚未确认，请稍后再次查询' : '没有待确认的下单请求，可重新获取报价'
    if (recovery.state === 'FAILED') { confirmedQuote.value = null; confirmedContext.value = null }
  } finally { submitting.value = false }
}

async function confirmQuotedOrder() {
  if (submitting.value || quoting.value) return
  let payload
  try {
    payload = buildQuotedOrderPayload(confirmedQuote.value,
      quotedContact(),
      confirmedContext.value, currentQuoteContext.value)
  } catch (error) { quoteError.value = error.message; return }
  submitting.value = true
  let requestKey
  try {
    const recovery = await recoverPendingOrder()
    if (recovery.state === 'RECOVERED') return
    if (recovery.state === 'PENDING' || recovery.state === 'MISSING') {
      quoteError.value = '上次下单结果尚未确认，请先查询原结果'
      return
    }
    // await 期间用户仍可能编辑购物车；发送前再次验证，但不能替换已确认金额。
    buildQuotedOrderPayload(confirmedQuote.value,
      quotedContact(),
      confirmedContext.value, currentQuoteContext.value)
    requestKey = await getOrCreatePendingRequest(ORDER_REQUEST_STORAGE_KEY,
      { userId: parseTokenPayload()?.userId || null, payload }, { prefix: 'order-create', persistPayload: true })
    const res = await createOrder(payload, requestKey)
    clearPendingRequest(ORDER_REQUEST_STORAGE_KEY, requestKey)
    ElMessage.success(res.message || '下单成功')
    quoteDialogVisible.value = false
    await cartStore.fetchCartList().catch(() => {})
    router.push(`/app/orders/${res.data.orderId}`)
  } catch (error) {
    quoteError.value = requestKey && !isDefinitiveRequestFailure(error)
      ? '下单结果尚未确认，请查询原结果，不要重新提交新的订单'
      : error.message || '下单结果尚未确认，请稍后查询'
    if (requestKey && isDefinitiveRequestFailure(error)) {
      clearPendingRequest(ORDER_REQUEST_STORAGE_KEY, requestKey)
      confirmedQuote.value = null
      confirmedContext.value = null
      quoteError.value += '，请重新获取报价并确认'
    }
  } finally { submitting.value = false }
}

async function recoverPendingOrder() {
  const pending = getPendingRequest(ORDER_REQUEST_STORAGE_KEY)
  if (!pending) return { state: 'NONE' }
  try {
    const res = await getOrderCreateResult(pending.requestKey)
    clearPendingRequest(ORDER_REQUEST_STORAGE_KEY, pending.requestKey)
    ElMessage.success('已恢复上次下单结果')
    router.push(`/app/orders/${res.data.orderId}`)
    return { state: 'RECOVERED', pending }
  } catch (error) {
    if (isMissingRequestResult(error)) {
      // 已确认请求可以原样重试；不得在结果未知时换报价或换请求键。
      const original = pending.payload
      if (original?.payload?.quoteNo && String(original.userId) === String(parseTokenPayload()?.userId)) {
        try {
          const res = await createOrder(original.payload, pending.requestKey)
          clearPendingRequest(ORDER_REQUEST_STORAGE_KEY, pending.requestKey)
          router.push(`/app/orders/${res.data.orderId}`)
          return { state: 'RECOVERED', pending }
        } catch (retryError) {
          if (isDefinitiveRequestFailure(retryError)) {
            clearPendingRequest(ORDER_REQUEST_STORAGE_KEY, pending.requestKey)
            return { state: 'FAILED', pending }
          }
          return { state: 'PENDING', pending }
        }
      }
      return { state: 'MISSING', pending }
    }
    if (isDefinitiveRequestFailure(error)) {
      clearPendingRequest(ORDER_REQUEST_STORAGE_KEY, pending.requestKey)
      return { state: 'FAILED', pending }
    }
    return { state: 'PENDING', pending }
  }
}

onMounted(async () => {
  quoteClock = setInterval(() => { currentTime.value = Date.now() }, 1000)
  if ((await recoverPendingOrder()).state === 'RECOVERED') return
  loadCart()
  loadAddresses()
  loadCoupons()
})
onUnmounted(() => { clearInterval(quoteClock); quoteSequence++ })
</script>

<style scoped lang="scss">
.cart-page {
  padding-top: 32px;
  padding-bottom: 160px;
}

.quote-items { display: grid; gap: 10px; margin: 20px 0; }
.quote-items > div { display: flex; justify-content: space-between; gap: 12px; }
.quote-footer { display: flex; justify-content: flex-end; flex-wrap: wrap; gap: 8px; }
.quote-footer .el-button { margin-left: 0; }

.page-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 20px;

  h1 {
    font-size: 24px;
    font-weight: 800;
    color: var(--gray-900);
  }
}

.multi-merchant-alert {
  margin-bottom: 16px;
  border-radius: var(--radius-md);
}

.cart-group {
  background: var(--surface-raised);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);
  margin-bottom: 16px;
  overflow: hidden;
}

.group-head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 14px 20px;
  background: var(--surface-soft);
  border-bottom: 1px solid var(--border-default);
  font-size: 14px;

  .shop-name {
    font-weight: 700;
    color: var(--gray-900);
  }

  .group-subtotal {
    margin-left: auto;
    font-size: 13px;
    color: var(--text-brand);
    font-weight: 700;
  }
}

.cart-row {
  display: flex;
  align-items: center;
  gap: 20px;
  padding: 14px 20px;
  border-bottom: 1px solid var(--gray-50);

  &:last-child {
    border-bottom: none;
  }
}

.row-main {
  flex: 1;
  min-width: 0;
}

.dish-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--gray-900);
}

.dish-tags {
  margin-top: 2px;
  font-size: 12px;
  color: var(--text-secondary);
}

.row-price {
  width: 80px;
  text-align: right;
  font-size: 13px;
  color: var(--gray-700);
}

.row-subtotal {
  width: 90px;
  text-align: right;
  font-size: 14px;
  font-weight: 700;
  color: var(--text-brand);
}

.panel {
  background: var(--surface-raised);
  border: 1px solid var(--border-default);
  border-radius: var(--radius-lg);
  padding: 20px;
  margin-bottom: 16px;
}

.panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;

  h3 {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    font-size: 15px;
    font-weight: 700;
    color: var(--gray-900);
  }
}

.address-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  width: 100%;
}

.address-radio {
  width: 100%;
  height: auto;
  padding: 12px 16px;
  margin-right: 0 !important;
  border-radius: var(--radius-md);

  :deep(.el-radio__label) {
    width: 100%;
  }
}

.addr-line {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13.5px;
  font-weight: 600;
  color: var(--gray-900);
}

.addr-detail {
  margin-top: 2px;
  font-size: 12.5px;
  color: var(--text-secondary);
  white-space: normal;
  line-height: 1.6;
}

.region-row {
  display: flex;
  gap: 8px;
  width: 100%;
}

/* ---------- 底部结算栏 ---------- */
.checkout-bar {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  z-index: 60;
  background: var(--surface-raised);
  border-top: 1px solid var(--border-default);
  box-shadow: var(--shadow-2);
  display: flex;
  align-items: center;
  gap: 24px;
  padding: 14px max(calc((100vw - var(--portal-max-width)) / 2 + 24px), 24px);
}

.coupon-select {
  display: flex;
  align-items: center;
  gap: 10px;
}

.coupon-label {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 13px;
  color: var(--gray-700);
  white-space: nowrap;
}

.summary {
  margin-left: auto;
  text-align: right;
}

.summary-line {
  font-size: 12.5px;
  color: var(--text-secondary);

  .discount {
    color: var(--text-secondary);
    margin-left: 10px;
  }
}

.payable {
  font-size: 13px;
  color: var(--gray-700);
}

.payable-amount {
  font-family: var(--font-display);
  font-size: 24px;
  font-weight: 800;
  color: var(--text-brand);
  font-variant-numeric: tabular-nums;
}

.checkout-btn {
  min-width: 160px;
  font-weight: 700;
  background: var(--action-primary-bg);
  color: var(--action-primary-text);
  border: none;

  &.is-disabled {
    background: var(--gray-300);
    color: var(--text-primary);
  }
}

@media (max-width: 720px) {
  .cart-page {
    padding-top: var(--space-6);
    padding-bottom: 230px;
  }

  .cart-row {
    display: grid;
    grid-template-columns: minmax(0, 1fr) auto 44px;
    gap: var(--space-3);
    padding: var(--space-4);
  }

  .row-main {
    grid-column: 1 / -1;
  }

  .row-price,
  .row-subtotal {
    width: auto;
  }

  .cart-row :deep(.el-input-number) {
    width: 144px;
    grid-column: 1;
    grid-row: 3;
  }

  .row-price { grid-column: 1 / -1; text-align: left; }
  .row-subtotal { grid-column: 2; grid-row: 3; }
  .cart-row > .el-button { grid-column: 3; grid-row: 3; }

  .panel {
    padding: var(--space-4);
  }

  .panel-head {
    align-items: flex-start;
    gap: var(--space-3);
  }

  .checkout-bar {
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(132px, auto);
    gap: var(--space-3);
    padding: var(--space-3) var(--space-4) calc(var(--space-3) + env(safe-area-inset-bottom));
  }

  .coupon-select {
    grid-column: 1 / -1;
    width: 100%;
  }

  .coupon-select :deep(.el-select) {
    min-width: 0;
    flex: 1;
    width: auto !important;
  }

  .summary {
    margin-left: 0;
    text-align: left;
  }

  .checkout-btn {
    min-width: 132px;
    min-height: 44px;
    height: auto;
    white-space: normal;
  }

  .region-row {
    flex-direction: column;
  }

  :deep(.el-dialog) {
    width: calc(100vw - 32px) !important;
  }
}

.cart-page :deep(.el-button) { min-height: 44px; }
.cart-row > .el-button { min-width: 44px; flex-shrink: 0; }
.cart-row :deep(.el-input-number) { height: 46px; width: 144px; flex-shrink: 0; }
.cart-row :deep(.el-input-number__increase),
.cart-row :deep(.el-input-number__decrease) { width: 44px; }
.cart-row :deep(.el-input__wrapper) { min-height: 46px; padding: 0 44px; }
.cart-row :deep(.el-input__inner) { height: 44px; }
.group-head { flex-wrap: wrap; }
.shop-name, .dish-name, .dish-tags, .addr-contact, .row-subtotal { overflow-wrap: anywhere; }
.group-subtotal { font-variant-numeric: tabular-nums; }
.addr-line { flex-wrap: wrap; }
.cart-page :deep(.el-empty__description p) { color: var(--text-secondary); }
.coupon-select :deep(.el-select__wrapper) { min-height: 44px; }
.summary { min-width: 0; overflow-wrap: anywhere; }
.checkout-requirement { font-size: 12px; color: var(--text-secondary); grid-column: 1 / -1; }
.quote-items > div { overflow-wrap: anywhere; }
.cart-page :deep(.el-button--danger:not(.is-disabled)) { color: var(--text-danger); }
.cart-page :deep(.el-button--primary.is-text) { color: var(--text-brand); }
.cart-page :deep(.el-button--primary:not(.is-disabled):not(.is-text):not(.is-link)) { background: var(--action-primary-bg); border-color: var(--action-primary-bg); color: var(--action-primary-text); }
.cart-page :deep(.el-tag) { --el-tag-text-color: var(--text-primary); }
</style>
