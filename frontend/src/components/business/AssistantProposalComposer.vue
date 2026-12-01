<template>
  <details class="proposal-composer" @toggle="openChoices">
    <summary>选择{{ labels[stage] }}方案（待本人确认）</summary>
    <p>生成方案不会执行操作，请在确认卡片中核对后点击确认。</p>
    <p v-if="error" class="proposal-error" role="alert">{{ error }}</p>
    <p v-if="loading">正在读取可选信息…</p>
    <fieldset :disabled="disabled || loading || Boolean(pending)">
      <template v-if="stage === 'CART'">
        <label>菜品<select v-model="form.dishId" aria-label="提案菜品" @change="form.skuId = ''">
          <option value="">请选择已查询详情的菜品</option>
          <option v-for="dish in detailedDishes" :key="dish.id" :value="String(dish.id)">{{ dish.name }}</option>
        </select></label>
        <p v-if="!detailedDishes.length">请先在聊天中查询菜品详情，取得规格后再选择。</p>
        <label v-if="selectedDish?.skus?.length">规格<select v-model="form.skuId" aria-label="提案规格">
          <option value="">请选择规格</option>
          <option v-for="sku in selectedDish.skus.filter(s => Number(s.status ?? 1) === 1)" :key="sku.id" :value="String(sku.id)">{{ sku.skuName || sku.skuKey }}</option>
        </select></label>
        <label>数量<input v-model="form.quantity" aria-label="提案数量" type="number" min="1" max="99" step="1" /></label>
      </template>
      <template v-else-if="stage === 'ORDER'">
        <p v-for="item in data.cart" :key="item.id">{{ item.dishName }} × {{ item.quantity }}</p>
        <label><input v-model="form.cartAccepted" type="checkbox" aria-label="使用当前购物车" />已核对，使用当前购物车商品</label>
        <label>收货地址<select v-model="form.addressId" aria-label="提案收货地址">
          <option value="">请选择收货地址</option>
          <option v-for="address in data.addresses" :key="address.id" :value="String(address.id)">{{ address.contactName }} {{ address.detailAddress || address.address }}</option>
        </select></label>
        <p>配送报价将显示在确认卡片中；本提案不使用优惠券。</p>
        <label>备注<input v-model="form.remark" aria-label="提案订单备注" maxlength="200" /></label>
      </template>
      <template v-else-if="stage === 'AFTER_SALE'">
        <p v-if="!orderId">请先进入本人订单详情页面，再选择售后方案。</p>
        <p v-else-if="data.overview && (!data.overview.enabled || !data.overview.canApply)">{{ data.overview.eligibilityMessage || '当前订单未开放独立售后申请' }}</p>
        <template v-else-if="data.overview">
          <label v-for="item in data.overview.items || []" :key="item.orderItemId">{{ item.dishName }}（可申请 {{ item.remainingQuantity }} 件）
            <input v-model="form.quantities[item.orderItemId]" :aria-label="`售后数量 ${item.dishName}`" type="number" min="0" :max="item.remainingQuantity" step="1" />
          </label>
          <label v-if="Number(data.overview.packagingRemaining) > 0"><input v-model="form.packagingSelected" type="checkbox" />申请包装费 ¥{{ data.overview.packagingRemaining }}</label>
          <label v-if="Number(data.overview.deliveryRemaining) > 0"><input v-model="form.deliverySelected" type="checkbox" />申请配送费 ¥{{ data.overview.deliveryRemaining }}</label>
          <label>申请原因<select v-model="form.reasonCode" aria-label="提案售后原因">
            <option value="">请选择原因</option>
            <option v-for="code in data.overview.allowedReasons || []" :key="code" :value="code">{{ afterSaleReasonLabels[code] || code }}</option>
          </select></label>
          <label>补充说明<input v-model="form.reasonDetails" aria-label="提案售后说明" maxlength="120" /></label>
          <p>如需上传私有凭证，请在订单页正式售后入口处理。申请提交不表示退款到账。</p>
        </template>
      </template>
    </fieldset>
    <button v-if="!pending" type="button" :disabled="disabled || loading" @click="generate">生成待确认方案</button>
    <template v-else>
      <p>本次选择已固定。结果未确认时，请查询原提案。</p>
      <button type="button" :disabled="disabled" @click="$emit('submit', pending)">查询原提案</button>
      <button type="button" :disabled="disabled" @click="resetSelection">重新选择（先处理原提案）</button>
    </template>
  </details>
</template>

<script setup>
import { computed, onBeforeUnmount, reactive, ref } from 'vue'
import { getAddressList } from '@/api/address'
import { getCartList } from '@/api/cart'
import { getAfterSaleOverview } from '@/api/afterSale'
import { afterSaleReasonLabels } from '@/utils/afterSale'
import { buildProposalSelection, freezeProposalSelection } from '@/utils/assistantProposal'

const props = defineProps({
  stage: { type: String, required: true }, dishes: { type: Array, default: () => [] },
  orderId: { type: [Number, String], default: null }, disabled: Boolean,
  loadOrderChoices: { type: Function, default: async () => {
    const [cart, addresses] = await Promise.all([getCartList(), getAddressList()])
    if (cart.code !== 200 || addresses.code !== 200) throw new Error('可选信息暂不可用')
    const records = value => Array.isArray(value) ? value : value?.records || []
    return { cart: records(cart.data), addresses: records(addresses.data) }
  } },
  loadAfterSale: { type: Function, default: async id => {
    const response = await getAfterSaleOverview('USER', id)
    if (response.code !== 200) throw new Error('售后选项暂不可用')
    return response.data
  } },
})
const emit = defineEmits(['submit'])
const labels = { CART: '加购', ORDER: '配送下单', AFTER_SALE: '售后申请' }
const form = reactive({ dishId: '', skuId: '', quantity: '', addressId: '', cartAccepted: false,
  remark: '', quantities: {}, packagingSelected: false, deliverySelected: false, reasonCode: '', reasonDetails: '' })
const data = reactive({ cart: [], addresses: [], overview: null })
const detailedDishes = computed(() => props.dishes.filter(dish => Array.isArray(dish.skus)))
const selectedDish = computed(() => detailedDishes.value.find(dish => String(dish.id) === form.dishId))
const loading = ref(false), error = ref(''), pending = ref(null)
let alive = true, loaded = false
onBeforeUnmount(() => { alive = false })
async function openChoices(event) {
  if (!event.target.open || loaded || loading.value || props.disabled || pending.value) return
  loading.value = true; error.value = ''
  try {
    if (props.stage === 'ORDER') {
      const choices = await props.loadOrderChoices()
      if (!alive) return
      data.cart = choices.cart; data.addresses = choices.addresses
    } else if (props.stage === 'AFTER_SALE' && props.orderId) {
      const overview = await props.loadAfterSale(props.orderId)
      if (!alive) return
      data.overview = overview
    }
    loaded = true
  } catch (err) { if (alive) error.value = err.message || '选项读取失败，请稍后重新打开' }
  finally { if (alive) loading.value = false }
}
function generate() {
  if (props.disabled || loading.value || pending.value) return
  try {
    const selection = buildProposalSelection(props.stage, form,
      { ...data, orderId: props.orderId, dishes: detailedDishes.value }, crypto.randomUUID())
    pending.value = freezeProposalSelection(selection)
    error.value = ''; emit('submit', pending.value)
  } catch (err) { error.value = err.message }
}
async function resetSelection() {
  if (props.disabled || loading.value) return
  pending.value = null; error.value = ''; loaded = false
  Object.assign(form, { dishId: '', skuId: '', quantity: '', addressId: '', cartAccepted: false,
    remark: '', quantities: {}, packagingSelected: false, deliverySelected: false, reasonCode: '', reasonDetails: '' })
  data.cart = []; data.addresses = []; data.overview = null
  await openChoices({ target: { open: true } })
}
</script>

<style scoped>
.proposal-composer { margin: 8px 12px; padding: 10px; border: 1px solid #d9e2e9; border-radius: 8px; font-size: 12px; max-height: 200px; overflow-y: auto; flex-shrink: 0; }
summary { cursor: pointer; font-weight: 600; }
fieldset { border: 0; margin: 0; padding: 0; min-width: 0; }
label { display: block; margin: 8px 0; }
select, input:not([type=checkbox]) { display: block; box-sizing: border-box; width: 100%; padding: 6px; margin-top: 4px; }
button { margin: 4px 6px 4px 0; padding: 6px; cursor: pointer; }
button:disabled { cursor: default; }
p { line-height: 1.5; }
.proposal-error { color: #a8262c; }
</style>
