<template>
  <div class="after-sale-preview">
    <strong>售后申请预览 · 订单 #{{ summary.orderId }}</strong>
    <ul><li v-for="item in items" :key="item.orderItemId">原商品 #{{ item.orderItemId }} × {{ item.quantity }}</li></ul>
    <p v-if="incomplete" role="alert">商品明细暂不可用，请重新生成方案。</p>
    <p>商品 ¥{{ money(summary.goodsRefund) }} + 包装 ¥{{ money(summary.packagingRefund) }} + 配送 ¥{{ money(summary.deliveryRefund) }}</p>
    <strong>预计退款 ¥{{ money(summary.userRefund) }}</strong>
    <p>{{ afterSaleReasonLabels[summary.reasonCode] }}{{ summary.reasonDetails ? `：${summary.reasonDetails}` : '' }}</p>
    <p>{{ summary.restoreStock ? '未制作商品按选定数量恢复库存' : '商品已开始制作，不恢复库存' }}。部分退款不恢复整张优惠券。</p>
    <p>提交后按原订单规则处理，请在售后记录中查看退款进度。方案或订单状态变化后需要重新确认。</p>
  </div>
</template>
<script setup>
import { afterSaleReasonLabels } from '@/utils/afterSale'
import { computed } from 'vue'
const props = defineProps({ summary: { type: Object, required: true } })
const items = computed(() => Array.isArray(props.summary.items) ? props.summary.items.filter(item => item && item.orderItemId && Number.isInteger(item.quantity) && item.quantity > 0) : [])
const incomplete = computed(() => !Array.isArray(props.summary.items) || items.value.length !== props.summary.items.length
  || (!items.value.length && !(Number(props.summary.goodsRefund) === 0
    && (Number(props.summary.packagingRefund) > 0 || Number(props.summary.deliveryRefund) > 0))))
const money = value => Number(value || 0).toFixed(2)
</script>
<style scoped>
.after-sale-preview { display: grid; gap: 8px; }.after-sale-preview p { margin: 0; }.after-sale-preview p:last-child { color: var(--text-tertiary); }
</style>
