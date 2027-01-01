<template>
  <div class="inventory-page">
    <InventorySummary :items="[
      ['新书入库',stats.newIn,'本'], ['新书出库',stats.newOut,'本'],
      ['旧书入库',stats.usedIn,'本'], ['旧书出库',stats.usedOut,'本']
    ]" />
    <el-card shadow="never">
      <el-form inline :model="query" @submit.prevent="search">
        <el-form-item label="教材">
          <el-tag v-if="query.textbookId" closable @close="clearBook">{{ route.query.title || '指定教材' }}</el-tag>
          <el-input v-else v-model="query.keyword" clearable placeholder="书名 / ISBN" @clear="search" />
        </el-form-item>
        <el-form-item label="类型">
          <el-select v-model="query.changeType" clearable placeholder="全部" @change="search">
            <el-option v-for="(label,i) in types" :key="i" :label="label" :value="i+1" />
          </el-select>
        </el-form-item>
        <el-form-item label="日期">
          <el-date-picker v-model="dates" type="daterange" start-placeholder="开始日期" end-placeholder="结束日期"
            range-separator="至" value-format="YYYY-MM-DD" style="width:255px" @change="chooseDate" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" native-type="submit">查询</el-button>
          <el-button @click="clearAll">重置</el-button>
        </el-form-item>
      </el-form>
      <InventoryUsedReport :report="report" :loading="reportLoading" />
      <el-table :data="list" v-loading="loading" border stripe empty-text="暂无库存流水">
        <el-table-column label="时间" width="154">
          <template #default="{row}">{{ time(row.createTime) }}</template>
        </el-table-column>
        <el-table-column label="教材 / ISBN" min-width="176">
          <template #default="{row}">{{ row.title }}<div class="muted">{{ row.isbn }}</div></template>
        </el-table-column>
        <el-table-column label="变动类型" align="center" width="134">
          <template #default="{row}">
            <el-tag :type="isLock(row) ? 'info' : row.quantity > 0 ? 'success' : 'warning'">
              {{ types[row.changeType-1] || '类型 ' + row.changeType }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="变动（本）" width="106" align="right">
          <template #default="{row}">{{ delta(row) > 0 ? '+' : '' }}{{ delta(row) }}</template>
        </el-table-column>
        <el-table-column label="变动前 → 后" width="126" align="center">
          <template #default="{row}">
            {{ row.beforeStock }} → {{ row.afterStock }}
            <div class="muted">{{ isLock(row) ? '可用量' : '在库量' }}</div>
          </template>
        </el-table-column>
        <el-table-column label="关联单据" min-width="238">
          <template #default="{row}">
            <el-button v-if="row.recycleOrderId" link type="primary" @click="openRecycle(row)">{{ row.orderNo }}</el-button>
            <template v-else-if="canOpenOrder(row)">
              <el-button link type="primary" :title="'只读查看批次 ' + row.batchNo + ' 及对应征订明细'" @click="openOrder(row)">{{ row.batchNo }}</el-button>
              <span class="muted"> · 明细 #{{ row.orderItemId }}</span>
            </template>
            <template v-else-if="row.batchNo">{{ row.batchNo }} · 明细 #{{ row.refId }}</template>
            <template v-else-if="row.refId">{{ refs[row.refType] || row.refType || '关联单据' }} #{{ row.refId }}</template>
            <span v-else class="muted">未关联单据</span>
          </template>
        </el-table-column>
        <el-table-column label="操作人" prop="operatorName" width="108" />
        <el-table-column label="备注" prop="remark" min-width="134" show-overflow-tooltip />
      </el-table>
      <div class="pager">
        <el-pagination v-model:current-page="query.page" v-model:page-size="query.size" background
          layout="total, sizes, prev, pager, next" :total="total" :page-sizes="[10,20,50]" @current-change="loadRecords" @size-change="search" />
      </div>
    </el-card>
    <RecycleDetail ref="detail" />
    <InventoryOrderItemDialog ref="orderDetail" />
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import request from '@/utils/request'
import { useInventoryList, time } from '../inventory/common'
import InventorySummary from '../inventory/InventorySummary.vue'
import InventoryUsedReport from '../inventory/InventoryUsedReport.vue'
import InventoryOrderItemDialog from '../inventory/InventoryOrderItemDialog.vue'
import RecycleDetail from '../recycle/RecycleDetail.vue'

const types = ['采购入库','新书发放','盘亏','盘盈','退货','新书预占','新书预占释放',
  '旧书回收','旧书报废','旧书预占','旧书预占释放','旧书发放']
const refs = { ORDER_ITEM: '征订明细', RETURN: '退货单', RECYCLE: '回收记录' }
const isLock = row => [6,7,10,11].includes(row.changeType)
// C 记录的预占数量为正数，界面按可用量实际变化显示负号。
const delta = row => [6,10].includes(row.changeType) ? -row.quantity : row.quantity
const router = useRouter()
const route = useRoute()
const detail = ref()
const orderDetail = ref()
const dates = ref(null)
const report = ref(null)
const reportLoading = ref(false)
let reportSeq = 0
const { query, list, total, stats, loading, load: loadRecords, search: searchRecords, reset: resetRecords } =
  useInventoryList('/admin/inventory/records',
    { keyword: '', textbookId: null, changeType: null, startDate: null, endDate: null }, true)
query.textbookId = Number(route.query.textbookId) || null

async function loadReport() {
  const current = ++reportSeq
  reportLoading.value = true
  report.value = null
  const keyword = query.keyword ? query.keyword.trim() : ''
  try {
    const data = await request.get('/admin/inventory/records/used-report', {
      params: {
        textbookId: query.textbookId,
        keyword: keyword || undefined,
        startDate: query.startDate,
        endDate: query.endDate
      }
    })
    if (current === reportSeq) report.value = data
  } catch {
    // 请求拦截器已提示，保留空值占位，避免把失败误显示成 0。
  } finally {
    if (current === reportSeq) reportLoading.value = false
  }
}
function loadAll() {
  return Promise.all([loadRecords(), loadReport()])
}
function search() {
  return Promise.all([searchRecords(), loadReport()])
}
function reset() {
  return Promise.all([resetRecords(), loadReport()])
}
function canOpenOrder(row) {
  return row.refType === 'ORDER_ITEM' && row.batchId != null && row.orderItemId != null && !!row.batchNo
}
function openOrder(row) {
  if (canOpenOrder(row)) orderDetail.value.open(row)
}
function chooseDate(range) {
  query.startDate = range?.[0]
  query.endDate = range?.[1]
  search()
}
function clearBook() {
  router.replace({ name: 'AdminInventoryRecords' })
  query.textbookId = null
  search()
}
function clearAll() {
  dates.value = null
  router.replace({ name: 'AdminInventoryRecords' })
  reset()
}
async function openRecycle(row) {
  try {
    detail.value.open(await request.get('/admin/recycles/' + row.recycleOrderId))
  } catch { /* 统一提示 */ }
}
onMounted(loadAll)
</script>
