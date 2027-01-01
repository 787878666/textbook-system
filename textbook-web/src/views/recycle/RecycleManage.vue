<template>
  <div class="inventory-page">
    <InventorySummary :items="summaryCards" />
    <el-card shadow="never">
      <el-form :model="query" inline @submit.prevent="search">
        <el-form-item label="关键字">
          <el-input v-model="query.keyword" clearable :placeholder="admin ? '单号 / 学号 / 姓名 / 教材' : '单号 / 书名 / ISBN'" @clear="search" />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="query.status" clearable placeholder="全部" @change="chooseStatus">
            <el-option v-for="(s,i) in statuses" :key="i" :label="s" :value="i" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" native-type="submit">查询</el-button>
          <el-button @click="reset">重置</el-button>
        </el-form-item>
      </el-form>
      <div class="toolbar">
        <el-button type="primary" @click="form.open()">{{ admin ? '代登记回收' : '申请旧书回收' }}</el-button>
        <span class="muted">{{ admin ? '合格教材在验收时入库，付款仅作模拟登记。' : '交书前请核对申请数量，待验收时可修改或撤销。' }}</span>
      </div>
      <el-table :data="list" v-loading="loading" border stripe empty-text="暂无回收申请">
        <el-table-column label="回收单号 / 申请时间" min-width="216">
          <template #default="{row}">{{ row.orderNo }}<div class="muted">{{ time(row.createTime) }}</div></template>
        </el-table-column>
        <el-table-column v-if="admin" label="学生 / 学号" min-width="110">
          <template #default="{row}">{{ row.studentName }}<div class="muted">{{ row.username }}</div></template>
        </el-table-column>
        <el-table-column label="教材" prop="titles" min-width="150" show-overflow-tooltip />
        <el-table-column label="册数" prop="quantity" width="68" align="center" />
        <el-table-column label="预计金额" width="106" align="right">
          <template #default="{row}">{{ money(row.estimatedAmount) }}</template>
        </el-table-column>
        <el-table-column label="合格金额" width="106" align="right">
          <template #default="{row}">{{ row.checkTime ? money(row.actualAmount) : '—' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="110" align="center">
          <template #default="{row}"><el-tag :type="tagTypes[row.status]">{{ statuses[row.status] }}</el-tag></template>
        </el-table-column>
        <el-table-column label="操作" fixed="right" :width="admin ? 187 : 150">
          <template #default="{row}">
            <el-button type="primary" link @click="show(row)">详情</el-button>
            <template v-if="row.status === 0">
              <template v-if="!admin || row.creatorId !== row.studentId">
                <el-button type="primary" link @click="show(row,'edit')">修改</el-button>
                <el-button type="danger" link @click="withdraw(row)">撤销</el-button>
              </template>
              <el-button v-if="admin" type="primary" link @click="show(row,'check')">验收</el-button>
            </template>
            <el-button v-if="admin && row.status === 1" type="primary" link @click="payOrder=row; method=''">确认付款</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="pager">
        <el-pagination v-model:current-page="query.page" v-model:page-size="query.size" background
          layout="total, sizes, prev, pager, next" :total="total" :page-sizes="[10,20,50]" @current-change="load" @size-change="search" />
      </div>
    </el-card>
    <RecycleForm ref="form" :admin="admin" :endpoint="endpoint" @saved="reset" />
    <RecycleDetail ref="detail" @saved="load" />
    <el-dialog v-if="admin" :model-value="!!payOrder" @close="payOrder=null" title="模拟付款登记" width="470px" class="inventory-dialog">
      <template v-if="payOrder">
        <el-descriptions :column="1">
          <el-descriptions-item label="回收单号">{{ payOrder.orderNo }}</el-descriptions-item>
          <el-descriptions-item label="收款学生">{{ payOrder.studentName }}（{{ payOrder.username }}）</el-descriptions-item>
          <el-descriptions-item label="本次全额付款"><span class="amount">{{ money(payOrder.actualAmount) }}</span></el-descriptions-item>
        </el-descriptions>
        <el-radio-group v-model="method">
          <el-radio v-for="(label,key) in methods" :key="key" :value="key">{{ label }}</el-radio>
        </el-radio-group>
        <div class="muted">仅记录付款方式和时间，不会发生真实转账。</div>
      </template>
      <template #footer>
        <el-button @click="payOrder=null">取消</el-button>
        <el-button type="primary" :loading="paying" :disabled="!method" @click="pay">确认已付款</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, ref, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useUserStore } from '@/stores/user'
import request from '@/utils/request'
import InventorySummary from '../inventory/InventorySummary.vue'
import { money, time, useInventoryList } from '../inventory/common'
import { statuses, tagTypes, methods } from './labels'
import RecycleForm from './RecycleForm.vue'
import RecycleDetail from './RecycleDetail.vue'

const admin = useUserStore().role === 'ADMIN'
const endpoint = admin ? '/admin/recycles' : '/student/recycles'
const { query, list, total, stats, loading, load, reset, search } = useInventoryList(endpoint, { keyword: '', status: null })
const statusFilter = computed(() => [null, undefined, ''].includes(query.status) ? null : query.status)
const summaryCards = computed(() => {
  const s = stats.value
  return [
    { label: '全部申请', value: s.total, unit: '单', filter: null },
    { label: '待验收', value: s.pending, unit: '单', filter: 0 },
    { label: admin ? '待付款' : '待收款', value: s.awaiting, unit: '单', filter: 1,
      note: (admin ? '待付 ' : '待收 ') + money(s.awaitingAmount) },
    { label: '已完成', value: s.completed, unit: '单', filter: 2,
      note: (admin ? '累计已付 ' : '累计收益 ') + money(s.paidAmount) }
  ].map(card => ({
    ...card,
    selected: statusFilter.value === card.filter,
    onSelect: () => chooseStatus(card.filter)
  }))
})
function chooseStatus(value) {
  query.status = [null, undefined, ''].includes(value) ? null : value
  return search()
}
const form = ref()
const detail = ref()
const method = ref('')
const payOrder = ref(null)
const paying = ref(false)

async function show(row, mode) {
  try {
    const data = await request.get(endpoint + '/' + row.id)
    if (mode && data.status !== 0) {
      ElMessage.warning('申请已处理，列表已更新')
      return load()
    }
    if (mode === 'edit') form.value.open(data)
    else detail.value.open(data, mode === 'check')
  } catch { /* 统一提示 */ }
}

async function withdraw(row) {
  try {
    await ElMessageBox.confirm('确定撤销回收单 ' + row.orderNo + ' 吗？撤销后可以重新申请。', '撤销申请',
      { confirmButtonText: '确认撤销', cancelButtonText: '取消', type: 'warning' })
    await request.put(endpoint + '/' + row.id + '/withdraw')
    ElMessage.success('申请已撤销')
    load()
  } catch { /* 用户取消或请求失败 */ }
}

async function pay() {
  if (!method.value || !payOrder.value || paying.value) return
  paying.value = true
  try {
    await request.post(endpoint + '/' + payOrder.value.id + '/pay', { method: method.value })
    ElMessage.success('已登记模拟付款')
    payOrder.value = null
    load()
  } catch {
    load()
  } finally {
    paying.value = false
  }
}

onMounted(load)
</script>
