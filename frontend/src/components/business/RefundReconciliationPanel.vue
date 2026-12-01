<template>
  <section aria-label="退款跨服务核对">
    <h4>退款跨服务核对</h4>
    <el-alert v-if="error" :title="error" type="warning" :closable="false" />
    <el-button :loading="checking" :disabled="loading" @click="reconcile">核对支付、钱包与售后</el-button>
    <el-button :loading="loading" :disabled="checking" @click="load">查看已保存报告</el-button>
    <el-table :data="rows.records" empty-text="尚未生成逐笔核对报告">
      <el-table-column prop="afterSaleNo" label="售后单" min-width="140" />
      <el-table-column label="支付退款"><template #default="{ row }">{{ money(row.paymentCents) }}</template></el-table-column>
      <el-table-column label="钱包入账"><template #default="{ row }">{{ money(row.walletCents) }}</template></el-table-column>
      <el-table-column label="售后批准"><template #default="{ row }">{{ money(row.orderCents) }}</template></el-table-column>
      <el-table-column label="累计支付 / 售后"><template #default="{ row }">{{ money(row.paymentCumulativeCents) }} / {{ money(row.orderCumulativeCents) }}</template></el-table-column>
      <el-table-column label="结果"><template #default="{ row }"><el-tag :type="row.verdict === 'MATCHED' ? 'success' : row.verdict === 'UNKNOWN' || row.verdict === 'PENDING' ? 'warning' : 'danger'">{{ labels[row.verdict] || '存在差异' }}</el-tag></template></el-table-column>
      <el-table-column prop="checkedTime" label="核对时间" min-width="150" />
    </el-table>
    <el-pagination v-if="rows.total > 10" :current-page="page" :page-size="10" :total="rows.total" layout="prev, pager, next" @current-change="changePage" />
    <p>服务不可用表示事实未知。核对不会自动补扣或退款；商家结算和营销资源分别复核。</p>
  </section>
</template>
<script setup>
import { ref, watch, onUnmounted } from 'vue'
import { getRefundReconciliation, reconcileRefunds } from '@/api/afterSale'
const props = defineProps({ orderId: { type: [Number, String], required: true } })
const rows = ref({ records: [], total: 0 }), page = ref(1), error = ref(''), loading = ref(false), checking = ref(false)
const labels = { MATCHED: '核对一致', UNKNOWN: '事实未知，待复核', PENDING: '仍在协调' }
const money = value => value == null ? '尚未确认' : `¥${(Number(value) / 100).toFixed(2)}`
let active = true, sequence = 0, generation = 0
async function load() {
  const current = ++sequence, id = props.orderId; loading.value = true; error.value = ''
  try { const result = await getRefundReconciliation(id, page.value); if (active && current === sequence) rows.value = result.data }
  catch (failure) { if (active && current === sequence) { rows.value = { records: [], total: 0 }; error.value = failure.message || '报告查询失败' } }
  finally { if (active && current === sequence) loading.value = false }
}
async function reconcile() {
  if (checking.value) return
  const current = generation, id = props.orderId; checking.value = true; error.value = ''
  try { await reconcileRefunds(id); if (active && current === generation) await load() }
  catch (failure) { if (active && current === generation) error.value = failure.message || '本轮核对尚未确认，请查询已保存报告' }
  finally { if (active && current === generation) checking.value = false }
}
function changePage(value) { page.value = value; load() }
watch(() => props.orderId, () => { generation++; sequence++; page.value = 1; checking.value = false; rows.value = { records: [], total: 0 }; load() }, { immediate: true })
onUnmounted(() => { active = false; generation++; sequence++ })
</script>
