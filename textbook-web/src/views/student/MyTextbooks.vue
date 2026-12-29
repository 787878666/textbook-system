<template>
  <div class="page-card">
    <el-card shadow="never" class="block">
      <template #header>
        <div class="card-header">
          <span>待选教材</span>
          <span class="header-tip">选择新书按全价缴费，选择旧书按新书价 50% 缴费；新书只发新书、旧书只发旧书，不能互相顶替。</span>
        </div>
      </template>

      <el-table v-loading="pendingLoading" :data="pendingItems" border stripe empty-text="当前没有需要选择的教材">
        <el-table-column label="课程" width="150">
          <template #default="{ row }">
            <div class="cell-main">{{ row.courseName }}</div>
            <div class="cell-sub">{{ row.courseCode }}</div>
          </template>
        </el-table-column>
        <el-table-column label="教材" min-width="220">
          <template #default="{ row }">
            <div class="cell-main">{{ row.textbookTitle }}</div>
            <div class="cell-sub">{{ row.publisher }} · {{ row.edition || '-' }} · ISBN {{ row.isbn }}</div>
          </template>
        </el-table-column>
        <el-table-column label="班级" width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ row.className }}</template>
        </el-table-column>
        <el-table-column label="新书价" width="96" align="right">
          <template #default="{ row }">¥{{ formatMoney(row.unitPrice) }}</template>
        </el-table-column>
        <el-table-column label="旧书价" width="96" align="right">
          <template #default="{ row }">¥{{ formatMoney(halfPrice(row.unitPrice)) }}</template>
        </el-table-column>
        <el-table-column label="已选 / 需求" width="110" align="center">
          <template #default="{ row }">{{ row.chosenCount || 0 }} / {{ row.quantity }}</template>
        </el-table-column>
        <el-table-column label="旧书名额" width="96" align="center">
          <template #default="{ row }">
            <el-tag :type="row.oldRemain > 0 ? 'success' : 'info'">剩 {{ row.oldRemain }} 本</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="缴费截止" width="140">
          <template #default="{ row }">{{ formatTime(row.deadline) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="170" fixed="right">
          <template #default="{ row }">
            <template v-if="isChosen(row.id)">
              <el-tag type="success">已选</el-tag>
            </template>
            <template v-else-if="isFull(row)">
              <el-tag type="info">名额已满</el-tag>
            </template>
            <template v-else>
              <el-button type="primary" link @click="handleChoose(row, 1)">选新书</el-button>
              <el-button
                type="warning"
                link
                :disabled="row.oldRemain <= 0"
                @click="handleChoose(row, 2)"
              >选旧书</el-button>
            </template>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-card shadow="never" class="block">
      <template #header>
        <div class="card-header">
          <span>我的教材</span>
          <el-button type="primary" link @click="reload">刷新</el-button>
        </div>
      </template>

      <el-table v-loading="orderLoading" :data="orders" border stripe empty-text="还没有选书记录">
        <el-table-column label="教材" min-width="220">
          <template #default="{ row }">
            <div class="cell-main">{{ row.textbookTitle }}</div>
            <div class="cell-sub">{{ row.courseName }} · {{ row.batchName }}</div>
          </template>
        </el-table-column>
        <el-table-column label="类型" width="80" align="center">
          <template #default="{ row }">
            <el-tag :type="row.bookType === 2 ? 'warning' : 'primary'">{{ row.bookTypeName }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="应付" width="96" align="right">
          <template #default="{ row }">¥{{ formatMoney(row.amountDue) }}</template>
        </el-table-column>
        <el-table-column label="缴费" width="96" align="center">
          <template #default="{ row }">
            <el-tag :type="row.payStatus === 1 ? 'success' : 'danger'">{{ row.payStatusName }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="缴费时间" width="140">
          <template #default="{ row }">{{ formatTime(row.payTime) }}</template>
        </el-table-column>
        <el-table-column label="领书" width="96" align="center">
          <template #default="{ row }">
            <el-tag :type="row.receiveStatus === 1 ? 'success' : 'info'">{{ row.receiveStatusName }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="批次状态" width="96" align="center">
          <template #default="{ row }">
            <el-tag :type="row.batchStatus === 1 ? 'success' : 'info'">{{ row.batchStatusName }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="领书时间" width="140">
          <template #default="{ row }">{{ formatTime(row.receiveTime) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="190" fixed="right">
          <template #default="{ row }">
            <template v-if="row.payStatus === 0 && canOperate(row)">
              <el-button type="primary" link @click="handlePay(row)">缴费</el-button>
              <el-button type="warning" link @click="openChange(row)">改选</el-button>
              <el-button type="danger" link @click="handleCancel(row)">取消</el-button>
            </template>
            <span v-if="row.payStatus === 0 && !canOperate(row)" class="wait-tip">已截止，未缴费</span>
            <span v-if="row.payStatus === 1 && row.receiveStatus === 0" class="wait-tip">等待教务发放</span>
            <span v-if="row.receiveStatus === 1" class="done-tip">已完成</span>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="changeVisible" title="改选教材类型" width="420px" destroy-on-close>
      <div v-if="currentOrder" class="change-info">
        《{{ currentOrder.textbookTitle }}》
      </div>
      <el-radio-group v-model="changeBookType">
        <el-radio :value="1">新书（全价 ¥{{ formatMoney(currentOrder?.unitPrice) }}）</el-radio>
        <el-radio :value="2">旧书（半价 ¥{{ formatMoney(halfPrice(currentOrder?.unitPrice)) }}）</el-radio>
      </el-radio-group>
      <template #footer>
        <el-button @click="changeVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitChange">确定改选</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/utils/request'

const pendingLoading = ref(false)
const orderLoading = ref(false)
const pendingItems = ref([])
const orders = ref([])

const changeVisible = ref(false)
const currentOrder = ref(null)
const changeBookType = ref(1)
const submitting = ref(false)

const chosenItemIds = computed(() => new Set(orders.value.map((o) => o.orderItemId)))

function isChosen(orderItemId) {
  return chosenItemIds.value.has(orderItemId)
}

function isFull(row) {
  return (row.chosenCount || 0) >= row.quantity
}

// 只有征订中且没过截止时间的记录才能缴费、改选、取消，和后端规则一致
function canOperate(row) {
  if (row.batchStatus !== 1) return false
  return !row.deadline || new Date(row.deadline) >= new Date()
}

function formatTime(value) {
  return value ? String(value).replace('T', ' ').slice(0, 16) : '-'
}

function formatMoney(value) {
  return value == null ? '0.00' : Number(value).toFixed(2)
}

function halfPrice(value) {
  return value == null ? 0 : Math.round(Number(value) * 50) / 100
}

async function loadPending() {
  pendingLoading.value = true
  try {
    pendingItems.value = (await request.get('/student/orders/pending-items')) || []
  } catch {
    pendingItems.value = []
  } finally {
    pendingLoading.value = false
  }
}

async function loadOrders() {
  orderLoading.value = true
  try {
    orders.value = (await request.get('/student/orders')) || []
  } catch {
    orders.value = []
  } finally {
    orderLoading.value = false
  }
}

async function reload() {
  await Promise.all([loadPending(), loadOrders()])
}

async function handleChoose(row, bookType) {
  try {
    await request.post('/student/orders', { orderItemId: row.id, bookType })
    ElMessage.success(bookType === 2 ? '已选择旧书，请尽快缴费' : '已选择新书，请尽快缴费')
    await reload()
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

async function handlePay(row) {
  try {
    await ElMessageBox.confirm(
      `确认缴纳《${row.textbookTitle}》（${row.bookTypeName}）¥${formatMoney(row.amountDue)} 吗？`,
      '缴费确认',
      { confirmButtonText: '确认缴费', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await request.post(`/student/orders/${row.id}/pay`)
    ElMessage.success('缴费成功')
    await reload()
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

function openChange(row) {
  currentOrder.value = row
  changeBookType.value = row.bookType
  changeVisible.value = true
}

async function submitChange() {
  if (!currentOrder.value) return
  submitting.value = true
  try {
    await request.put(`/student/orders/${currentOrder.value.id}/book-type`, {
      bookType: changeBookType.value
    })
    ElMessage.success('已改选')
    changeVisible.value = false
    await reload()
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    submitting.value = false
  }
}

async function handleCancel(row) {
  try {
    await ElMessageBox.confirm(`确定取消《${row.textbookTitle}》的选书记录吗？`, '提示', {
      confirmButtonText: '取消选书',
      cancelButtonText: '返回',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await request.delete(`/student/orders/${row.id}`)
    ElMessage.success('已取消')
    await reload()
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

onMounted(reload)
</script>

<style scoped>
.block {
  margin-bottom: 16px;
}
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.header-tip {
  color: #909399;
  font-size: 12px;
}
.cell-main {
  color: #303133;
  font-weight: 500;
  line-height: 22px;
}
.cell-sub {
  color: #909399;
  font-size: 12px;
  line-height: 18px;
}
.wait-tip {
  color: #e6a23c;
  font-size: 12px;
}
.done-tip {
  color: #67c23a;
  font-size: 12px;
}
.change-info {
  margin-bottom: 12px;
  color: #303133;
  font-weight: 500;
}
</style>
