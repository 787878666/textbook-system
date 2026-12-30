<template>
  <div class="page-card">
    <el-card shadow="never">
      <div class="summary-row">
        <div class="summary-item">
          <span>已通过申报</span>
          <strong>{{ summary.approved }}</strong>
        </div>
        <div class="summary-item">
          <span>已进入征订</span>
          <strong>{{ summary.inBatch }}</strong>
        </div>
        <div class="summary-item paid">
          <span>已缴费人数</span>
          <strong>{{ summary.paid }}</strong>
        </div>
        <div class="summary-item received">
          <span>已领取人数</span>
          <strong>{{ summary.received }}</strong>
        </div>
        <div class="summary-item gap">
          <span>新书待补缺口</span>
          <strong>{{ summary.gap }}</strong>
        </div>
      </div>

      <el-table v-loading="loading" :data="rows" border stripe>
        <el-table-column label="课程" width="125">
          <template #default="{ row }">
            <div class="cell-main">{{ row.courseName }}</div>
            <div class="cell-sub">{{ row.courseCode }}</div>
          </template>
        </el-table-column>
        <el-table-column label="选用教材" width="165">
          <template #default="{ row }">
            <div class="cell-main">{{ row.textbookTitle }}</div>
            <div class="cell-sub">{{ row.publisher || '' }} {{ row.edition || '' }}</div>
          </template>
        </el-table-column>
        <el-table-column label="班级" width="125">
          <template #default="{ row }">
            <div>{{ row.className }}</div>
            <div class="cell-sub">{{ row.classNo }} · {{ row.semester }}</div>
          </template>
        </el-table-column>
        <el-table-column label="征订批次" width="170">
          <template #default="{ row }">
            <template v-if="row.batchId">
              <div class="cell-main">{{ row.batchName }}</div>
              <div class="cell-sub">{{ row.batchNo }} · {{ row.batchStatusName }}</div>
            </template>
            <span v-else class="muted">尚未生成征订批次</span>
          </template>
        </el-table-column>
        <el-table-column label="明细状态" width="90" align="center">
          <template #default="{ row }">
            <span v-if="row.orderItemId" class="item-status" :class="`status-${row.itemStatus}`">
              {{ row.itemStatusName }}
            </span>
            <span v-else class="muted">-</span>
          </template>
        </el-table-column>
        <el-table-column prop="quantity" label="需求" width="68" align="center" />
        <el-table-column label="已缴费" width="128" align="center">
          <template #default="{ row }">
            <div>{{ row.paidTotal }} 人</div>
            <div class="cell-sub">新 {{ row.paidNewCount }} / 旧 {{ row.paidOldCount }}</div>
          </template>
        </el-table-column>
        <el-table-column label="已领取" width="85" align="center">
          <template #default="{ row }">{{ row.receivedTotal }} 人</template>
        </el-table-column>
        <el-table-column label="待补缺口" width="95" align="center">
          <template #default="{ row }">
            <span v-if="!row.orderItemId" class="muted">—</span>
            <span v-else-if="row.shortageQty == null" class="muted">待结算</span>
            <span v-else-if="row.shortageQty > 0" class="gap-text">{{ row.shortageQty }} 本</span>
            <span v-else class="ok-text">无缺口</span>
          </template>
        </el-table-column>
        <el-table-column label="截止时间" width="145">
          <template #default="{ row }">{{ formatTime(row.deadline) }}</template>
        </el-table-column>
      </el-table>

      <el-empty v-if="!loading && rows.length === 0" description="暂无已通过的教材申报" :image-size="70" />
    </el-card>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import request from '@/utils/request'

const loading = ref(false)
const rows = ref([])

const summary = computed(() => {
  return rows.value.reduce((result, row) => {
    result.approved += 1
    if (row.batchId) result.inBatch += 1
    result.paid += row.paidTotal || 0
    result.received += row.receivedTotal || 0
    result.gap += row.shortageQty || 0
    return result
  }, { approved: 0, inBatch: 0, paid: 0, received: 0, gap: 0 })
})

function formatTime(value) {
  return value ? String(value).replace('T', ' ').slice(0, 16) : '-'
}

async function fetchFulfillment() {
  loading.value = true
  try {
    rows.value = (await request.get('/teacher/portal/fulfillment')) || []
  } catch {
    rows.value = []
  } finally {
    loading.value = false
  }
}

onMounted(fetchFulfillment)
</script>

<style scoped>
.summary-row {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  padding-bottom: 16px;
  margin-bottom: 16px;
  border-bottom: 1px solid #ebeef5;
}
.summary-item {
  padding: 0 20px;
  border-left: 1px solid #ebeef5;
}
.summary-item:first-child {
  padding-left: 0;
  border-left: none;
}
.summary-item span {
  display: block;
  color: #909399;
  font-size: 13px;
  line-height: 19px;
}
.summary-item strong {
  display: block;
  margin-top: 3px;
  color: #303133;
  font-size: 25px;
  line-height: 31px;
}
.summary-item.paid strong {
  color: #2f6fcf;
}
.summary-item.received strong {
  color: #389e0d;
}
.summary-item.gap strong {
  color: #cf1322;
}
.cell-main {
  color: #303133;
  font-weight: 500;
  line-height: 21px;
}
.cell-sub {
  color: #909399;
  font-size: 12px;
  line-height: 18px;
}
.muted {
  color: #a0a8b5;
  font-size: 12px;
}
.ok-text {
  color: #389e0d;
  font-size: 12px;
}
.gap-text {
  color: #cf1322;
  font-size: 13px;
  font-weight: 600;
}
.item-status {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 10px;
  font-size: 12px;
  line-height: 18px;
}
.status-0 {
  background: #f4f4f5;
  color: #606266;
}
.status-1 {
  background: #e8f1ff;
  color: #2f6fcf;
}
.status-2 {
  background: #fff7e6;
  color: #d48806;
}
.status-3 {
  background: #ecfdf3;
  color: #389e0d;
}
</style>
