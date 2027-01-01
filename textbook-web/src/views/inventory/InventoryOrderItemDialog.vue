<template>
  <el-dialog v-model="visible" title="征订批次与明细（只读）" width="820px" class="inventory-dialog"
    :close-on-click-modal="false" destroy-on-close>
    <template v-if="record">
      <div class="dialog-meta">
        <span>流水 #{{ record.id }}</span>
        <span>{{ time(record.createTime) }}</span>
        <el-tag size="small" type="info">只读查看</el-tag>
      </div>
      <el-descriptions title="对应批次" :column="2" border size="small">
        <el-descriptions-item label="批次号">{{ record.batchNo || '—' }}</el-descriptions-item>
        <el-descriptions-item label="批次状态">
          <el-tag :type="tagType(record.batchStatus)">{{ record.batchStatusName || '—' }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="批次名称">{{ record.batchName || '—' }}</el-descriptions-item>
        <el-descriptions-item label="学期">{{ record.semester || '—' }}</el-descriptions-item>
      </el-descriptions>
      <el-descriptions title="对应征订明细" :column="2" border size="small">
        <el-descriptions-item label="明细编号">#{{ record.orderItemId != null ? record.orderItemId : record.refId }}</el-descriptions-item>
        <el-descriptions-item label="明细状态">
          <el-tag :type="tagType(record.itemStatus)">{{ record.itemStatusName || '—' }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="班级">{{ classText }}</el-descriptions-item>
        <el-descriptions-item label="课程">{{ record.courseName || '—' }}</el-descriptions-item>
        <el-descriptions-item label="教材" :span="2">
          <div>{{ record.itemTextbookTitle || '—' }}</div>
          <div v-if="record.itemIsbn" class="muted">ISBN {{ record.itemIsbn }}</div>
        </el-descriptions-item>
        <el-descriptions-item label="需求数量">{{ withUnit(record.itemQuantity) }}</el-descriptions-item>
        <el-descriptions-item label="旧书库存抵扣">{{ withUnit(record.useOldQty) }}</el-descriptions-item>
        <el-descriptions-item label="新书库存抵扣">{{ withUnit(record.useStockQty) }}</el-descriptions-item>
        <el-descriptions-item label="采购数量">{{ withUnit(record.purchaseQty) }}</el-descriptions-item>
      </el-descriptions>
      <p class="notice">仅查看该条流水关联的批次与征订明细，不修改库存、流水、批次或订单数据。</p>
    </template>
    <template #footer>
      <el-button @click="visible = false">关闭</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, ref } from 'vue'
import { time } from './common'

const visible = ref(false)
const record = ref(null)
const tagType = status => ({ 0: 'info', 1: 'primary', 2: 'warning', 3: 'success' }[status] || 'info')
const withUnit = value => value == null ? '—' : value + ' 本'
const classText = computed(() => {
  const row = record.value
  if (!row) return '—'
  if (row.className && row.classNo) return row.className + '（' + row.classNo + '）'
  return row.className || row.classNo || '—'
})

function open(row) {
  record.value = row
  visible.value = true
}
defineExpose({ open })
</script>

<style scoped>
.dialog-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 12px;
  font-size: 13px;
  color: var(--el-text-color-regular);
}
.muted { margin-top: 2px; font-size: 12px; line-height: 1.5; color: var(--el-text-color-secondary); }
.notice {
  margin: 0;
  padding: 8px 10px;
  border-radius: 4px;
  background: var(--el-fill-color-light);
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-text-color-secondary);
}
</style>
