<template>
  <dl class="charge-summary">
    <div v-for="row in rows" :key="row[0]" :class="{ discount: row[2] }">
      <dt>{{ row[0] }}</dt><dd>{{ row[2] ? '-' : '' }}{{ moneyText(charges[row[1]]) }}</dd>
    </div>
    <div class="charge-total"><dt>订单应付金额</dt><dd>{{ moneyText(charges.totalAmount) }}</dd></div>
  </dl>
</template>

<script setup>
import { moneyText } from '@/utils/orderQuote'
defineProps({ charges: { type: Object, required: true } })
const rows = [
  ['商品金额', 'goodsAmount'], ['商家承担优惠', 'merchantDiscount', true],
  ['平台承担优惠', 'platformDiscount', true], ['包装费', 'packagingFee'], ['配送费', 'deliveryFee']
]
</script>

<style scoped>
.charge-summary { display: grid; gap: 10px; margin: 0; min-width: 0; }
.charge-summary > div { display: flex; justify-content: space-between; gap: 16px; }
dt { color: var(--text-secondary); flex-shrink: 0; }
dd { margin: 0; min-width: 0; text-align: right; font-variant-numeric: tabular-nums; overflow-wrap: anywhere; }
.discount dd { color: var(--text-secondary); }
.charge-total { padding-top: 12px; border-top: 1px solid var(--border-default); font-weight: 700; }
.charge-total dd { color: var(--text-brand); }
</style>
