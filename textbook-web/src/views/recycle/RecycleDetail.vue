<template>
  <el-dialog v-model="visible" :title="checking ? '旧书验收' : '回收单详情'" width="950px"
    class="inventory-dialog" :close-on-click-modal="false" destroy-on-close>
    <template v-if="order">
      <el-descriptions border :column="2">
        <el-descriptions-item label="回收单号">{{ order.orderNo }}</el-descriptions-item>
        <el-descriptions-item label="状态"><el-tag :type="tagTypes[order.status]">{{ statuses[order.status] }}</el-tag></el-descriptions-item>
        <el-descriptions-item label="交书学生">{{ order.studentName }}（{{ order.username }}）</el-descriptions-item>
        <el-descriptions-item label="申请时间">{{ time(order.createTime) }}</el-descriptions-item>
        <el-descriptions-item v-if="order.copyId" label="书架册号">#{{ order.copyId }}</el-descriptions-item>
        <el-descriptions-item v-if="order.handlerName" label="验收人">{{ order.handlerName }}</el-descriptions-item>
        <el-descriptions-item v-if="order.checkTime" label="验收时间">{{ time(order.checkTime) }}</el-descriptions-item>
        <el-descriptions-item v-if="order.payTime" label="付款记录">{{ methods[order.payMethod] }}（模拟） · {{ order.payerName }}</el-descriptions-item>
        <el-descriptions-item v-if="order.payTime" label="付款时间">{{ time(order.payTime) }}</el-descriptions-item>
      </el-descriptions>
      <div v-if="checking" class="check-line">
        <span v-if="order.copyId">请核对册号和实物。若不合格，请退回实物后再提交验收。</span>
        <span v-else>每行分满后，先减少已填数量再改分其他项。实物不齐时，请先修改申请。</span>
        <el-button type="primary" plain size="small" @click="allAccepted">全部合格</el-button>
      </div>
      <el-table :data="order.items" border max-height="360">
        <el-table-column label="教材 / ISBN" min-width="172">
          <template #default="{row}">{{ row.title }}<div class="muted">{{ row.isbn }} {{ row.edition }}</div></template>
        </el-table-column>
        <el-table-column label="单价" align="right" width="98">
          <template #default="{row}">{{ money(row.recyclePrice) }}</template>
        </el-table-column>
        <el-table-column label="申请" prop="quantity" width="64" align="center" />
        <template v-if="checking || order.checkTime">
          <el-table-column v-for="(label,key) in outcomes" :key="key" :label="label" align="center" :width="checking ? 114 : 100">
            <template #default="{row}">
              <el-input-number v-if="checking" v-model="row[key]" :min="0" :max="limitFor(row, key)"
                :disabled="limitFor(row, key) === 0" :value-on-clear="0" step-strictly @change="verified=false"
                controls-position="right" :aria-label="row.title + label" style="width:100%;max-width:86px" />
              <span v-else>{{ row[key] }}</span>
            </template>
          </el-table-column>
        </template>
        <el-table-column v-if="checking" label="已核对" width="78" align="center">
          <template #default="{row}"><el-tag :type="matches(row) ? 'success' : 'warning'">{{ checked(row) }}/{{ row.quantity }}</el-tag></template>
        </el-table-column>
      </el-table>
      <div class="summary-line">
        预计回收 {{ money(order.estimatedAmount) }}
        <template v-if="checking || order.checkTime">
          <span>{{ order.status === 2 ? '已付款' : '合格金额' }}</span>
          <strong class="amount">{{ money(checking ? acceptedAmount : order.actualAmount) }}</strong>
        </template>
      </div>
      <el-checkbox v-if="checking" v-model="verified">已核对每种教材的实交数量、ISBN、版次、正版及成色</el-checkbox>
    </template>
    <template #footer>
      <el-button @click="visible=false">{{ checking ? '取消' : '关闭' }}</el-button>
      <el-button v-if="checking" type="primary" :disabled="!verified || !order.items.every(matches)" :loading="saving" @click="submit">确认验收</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/utils/request'
import { money, time } from '../inventory/common'
import { statuses, tagTypes, methods, outcomes } from './labels'

const emit = defineEmits(['saved'])
const visible = ref(false)
const checking = ref(false)
const saving = ref(false)
const verified = ref(false)
const order = ref(null)
const keys = Object.keys(outcomes)
const checked = row => keys.reduce((n, key) => n + (row[key] || 0), 0)
// 四种结果共用申请数量。保留当前项已分配的份额，分满后仍可下调。
const limitFor = (row, key) => Math.max(0, row.quantity - checked(row) + (row[key] || 0))
const matches = row => keys.every(key => Number.isInteger(row[key])) && checked(row) === row.quantity
const acceptedAmount = computed(() => order.value.items.reduce((sum, i) => sum + Math.round(i.recyclePrice * 100) * (i.accepted || 0), 0) / 100)

function allAccepted() {
  verified.value = false
  for (const row of order.value.items) {
    for (const key of keys) row[key] = key === 'accepted' ? row.quantity : 0
  }
}

function open(data, inspect = false) {
  order.value = data
  checking.value = inspect
  verified.value = false
  visible.value = true
}
defineExpose({ open })

async function submit() {
  if (saving.value || !verified.value || !order.value.items.every(matches)) return
  const items = order.value.items.map(({id, accepted, wrongEdition, pirated, damaged}) =>
    ({ itemId: id, accepted, wrongEdition, pirated, damaged }))
  const count = items.reduce((sum, i) => sum + i.accepted, 0)
  saving.value = true
  try {
    await ElMessageBox.confirm(count ? '合格 ' + count + ' 本，将入库并生成待付款记录，确认验收？' : '本单全部不合格，将退回全部教材，确认验收？',
      '核对结果', { type: 'warning', confirmButtonText: '确认提交', cancelButtonText: '返回核对' })
    await request.post('/admin/recycles/' + order.value.id + '/check', { items })
    visible.value = false
    ElMessage.success(count ? '验收完成，合格教材已入库' : '验收完成，全部不合格')
    emit('saved')
  } catch {
    // 取消时保留当前输入
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
.check-line { display: flex; align-items: center; justify-content: space-between; gap: 12px; margin-bottom: 12px; }
</style>
