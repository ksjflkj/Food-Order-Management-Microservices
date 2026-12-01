<template>
  <section aria-label="售后结算与追偿" class="settlement-panel">
    <div class="heading"><h4>售后结算与追偿</h4><el-button :loading="loading" @click="load">核对结算</el-button></div>
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <template v-if="check">
      <el-alert :type="check.balanced ? 'success' : 'warning'" :closable="false" :title="check.balanced ? '商家库金额与来源核对一致' : '商家库存在账务差异，请平台复核'" />
      <p>{{ check.baselineReceived ? '原订单收入基准已收到' : '原订单收入基准尚未到达，调整已保存' }}；基准 ¥{{ money(check.baselineCents) }}，应得减少 ¥{{ money(check.actualAdjustmentCents) }}，逻辑剩余 ¥{{ money(check.logicalRemainingCents) }}。</p>
      <p>本订单尚待追偿 ¥{{ money(check.orderRemainingDebtCents) }}。追偿与用户资金到账分别处理。</p>
    </template>
    <p v-else-if="!loading && !error">尚未收到本订单的收入基准或售后冻结事实。</p>
    <el-table v-if="rows.records.length" :data="rows.records" aria-label="逐笔结算调整">
      <el-table-column prop="afterSaleNo" label="售后单" min-width="160" />
      <el-table-column label="用户退款"><template #default="{ row }">¥{{ money(row.userRefundCents) }}</template></el-table-column>
      <el-table-column label="补贴撤回"><template #default="{ row }">¥{{ money(row.subsidyWithdrawalCents) }}</template></el-table-column>
      <el-table-column label="可用扣减"><template #default="{ row }">¥{{ money(row.availableDebitCents) }}</template></el-table-column>
      <el-table-column label="冻结消费"><template #default="{ row }">¥{{ money(row.frozenConsumedCents) }}</template></el-table-column>
      <el-table-column label="剩余追偿"><template #default="{ row }">¥{{ money(row.remainingDebtCents) }}</template></el-table-column>
      <el-table-column label="调整阶段"><template #default="{ row }">{{ row.beforeBaseline ? '收入基准前' : '收入基准后' }}</template></el-table-column>
    </el-table>
    <el-pagination v-if="rows.total > 10" :current-page="page" :page-size="10" :total="rows.total" layout="prev, pager, next" @current-change="changePage" />
    <p class="muted">核对仅包含商家库已收到的事实；支付、钱包及其他资源进度需要分别核对。</p>
  </section>
</template>
<script setup>
import { ref, watch, onUnmounted } from 'vue'
import { getAfterSaleSettlementCheck, getAfterSaleSettlementAdjustments } from '@/api/afterSale'
const props = defineProps({ orderId: { type: [Number, String], required: true }, merchantId: { type: [Number, String], required: true }, role: { type: String, required: true } })
const check = ref(null), rows = ref({ records: [], total: 0 }), page = ref(1), loading = ref(false), error = ref('')
let active = true, sequence = 0
const money = cents => (Number(cents || 0) / 100).toFixed(2)
async function load() {
  const current = ++sequence, order = props.orderId, merchant = props.merchantId, role = props.role
  loading.value = true; error.value = ''
  const results = await Promise.allSettled([getAfterSaleSettlementCheck(role, order, merchant), getAfterSaleSettlementAdjustments(role, order, merchant, page.value)])
  if (!active || current !== sequence) return
  check.value = results[0].status === 'fulfilled' ? results[0].value.data : null
  rows.value = results[1].status === 'fulfilled' ? results[1].value.data : { records: [], total: 0 }
  error.value = results.filter(result => result.status === 'rejected').map(result => result.reason?.message || '结算查询失败').join('；')
  loading.value = false
}
function changePage(value) { page.value = value; load() }
watch(() => [props.orderId, props.merchantId, props.role], () => { sequence++; check.value = null; rows.value = { records: [], total: 0 }; page.value = 1; load() }, { immediate: true })
onUnmounted(() => { active = false; sequence++ })
</script>
<style scoped>
.settlement-panel { margin-top: 16px; border-top: 1px solid var(--el-border-color); padding-top: 12px; }
.heading { display: flex; align-items: center; justify-content: space-between; }
.muted { color: var(--el-text-color-secondary); font-size: 13px; }
</style>
