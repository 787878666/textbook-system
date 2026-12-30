<template>
  <div class="page-card">
    <el-card shadow="never">
      <el-form :inline="true" :model="query" @submit.prevent>
        <el-form-item label="状态">
          <el-select v-model="query.status" clearable placeholder="全部" style="width: 130px" @change="handleSearch">
            <el-option v-for="s in BATCH_STATUS" :key="s.value" :label="s.label" :value="s.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="学期">
          <el-input
            v-model="query.semester"
            clearable
            placeholder="如 2026-2027-1"
            style="width: 170px"
            @keyup.enter="handleSearch"
            @clear="handleSearch"
          />
        </el-form-item>
        <el-form-item label="关键字">
          <el-input
            v-model="query.keyword"
            clearable
            placeholder="批次号 / 批次名称"
            style="width: 220px"
            @keyup.enter="handleSearch"
            @clear="handleSearch"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="handleSearch">查询</el-button>
          <el-button @click="handleReset">重置</el-button>
          <el-button type="success" @click="openCreate">新建征订批次</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="list" border stripe>
        <el-table-column label="批次" width="190">
          <template #default="{ row }">
            <div class="cell-main">{{ row.batchName }}</div>
            <div class="cell-sub">{{ row.batchNo }} · {{ row.semester }}</div>
          </template>
        </el-table-column>
        <el-table-column label="履约方式" width="104" align="center">
          <template #default="{ row }">
            <el-tag :type="row.flowMode === 1 ? 'warning' : 'info'" effect="plain">
              {{ row.flowMode === 1 ? '分次履约' : '旧整笔' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="截止时间" width="140">
          <template #default="{ row }">{{ formatTime(row.deadline) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="batchTagType(row.status)">{{ row.statusName }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="预测（需求 / 旧书 / 新书现货 / 采购）" min-width="260">
          <template #default="{ row }">
            <div class="calc-line">
              <span>{{ row.totalQuantity || 0 }}</span>
              <span class="sep">/</span>
              <span class="old">{{ row.totalUseOldQty || 0 }}</span>
              <span class="sep">/</span>
              <span class="new">{{ row.totalUseStockQty || 0 }}</span>
              <span class="sep">/</span>
              <span class="buy">{{ row.totalPurchaseQty || 0 }}</span>
            </div>
            <div v-if="row.flowMode === 1" class="cell-main">
              {{ row.settledPurchaseQty == null ? '待截止结算' : '结算需采购 ' + row.settledPurchaseQty + ' 本' }}
            </div>
            <div class="cell-sub">{{ row.itemCount || 0 }} 条明细 · 新书口径 ¥{{ formatMoney(row.totalAmount) }}</div>
          </template>
        </el-table-column>
        <el-table-column label="选书 / 缴费 / 领书" width="150" align="center">
          <template #default="{ row }">
            {{ row.chosenCount || 0 }} / {{ row.paidCount || 0 }} / {{ row.receivedCount || 0 }}
          </template>
        </el-table-column>
        <el-table-column label="缴费金额" width="100" align="right">
          <template #default="{ row }">¥{{ formatMoney(row.paidAmount) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="280" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link @click="openDetail(row)">详情</el-button>
            <el-button v-if="row.flowMode === 1" type="primary" link @click="goProcurement(row)">查看结算</el-button>
            <el-button v-if="row.status === 0" type="success" link @click="handlePublish(row)">发布</el-button>
            <el-button v-if="row.status === 1" type="warning" link @click="handleClose(row)">截止</el-button>
            <el-button v-if="row.status === 2" type="success" link @click="handleFinish(row)">完成</el-button>
            <el-button v-if="row.status === 0" type="danger" link @click="handleDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pager">
        <el-pagination
          v-model:current-page="query.page"
          v-model:page-size="query.size"
          background
          layout="total, sizes, prev, pager, next"
          :total="total"
          :page-sizes="[10, 20, 50]"
          @current-change="fetchList"
          @size-change="handleSizeChange"
        />
      </div>
    </el-card>

    <!-- 新建批次 -->
    <el-dialog v-model="createVisible" title="新建征订批次" width="900px" destroy-on-close>
      <el-form :model="createForm" label-width="110px">
        <el-form-item label="批次名称" required>
          <el-input v-model="createForm.batchName" maxlength="100" placeholder="如 2026-2027-1 秋季教材征订" />
        </el-form-item>
        <el-form-item label="学期" required>
          <el-input v-model="createForm.semester" placeholder="如 2026-2027-1" style="width: 220px" @change="loadCandidates" />
        </el-form-item>
        <el-form-item label="缴费截止时间" required>
          <el-date-picker
            v-model="createForm.deadline"
            type="datetime"
            value-format="YYYY-MM-DDTHH:mm:ss"
            placeholder="选择截止时间"
          />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="createForm.remark" maxlength="255" show-word-limit />
        </el-form-item>
        <el-form-item label="选用申请" required>
          <div class="candidate-box">
            <div class="candidate-tip">
              只列出该学期已通过审核、且尚未被其他批次收录的选用申请。
            </div>
            <el-table
              v-loading="candidateLoading"
              :data="candidates"
              border
              height="260"
              @selection-change="onCandidateSelect"
            >
              <el-table-column type="selection" width="46" />
              <el-table-column prop="courseName" label="课程" min-width="120" />
              <el-table-column prop="textbookTitle" label="教材" min-width="160" show-overflow-tooltip />
              <el-table-column prop="className" label="班级" min-width="120" />
              <el-table-column prop="studentCount" label="预计人数" width="86" align="center" />
              <el-table-column label="单价" width="86" align="right">
                <template #default="{ row }">¥{{ formatMoney(row.price) }}</template>
              </el-table-column>
            </el-table>
            <div class="candidate-tip">已选 {{ createForm.selectionIds.length }} 条</div>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitCreate">创建并测算</el-button>
      </template>
    </el-dialog>

    <!-- 批次详情 -->
    <el-dialog v-model="detailVisible" :title="detailTitle" width="1120px" destroy-on-close>
      <div v-if="detail">
        <el-alert
          v-if="splitFulfillment"
          class="split-alert"
          type="info"
          :closable="false"
          show-icon
          title="分次履约说明"
          description="发布时显示预计需求。截止后按学生实付数量结算，教务可在采购与验收页分次收货，按已备数量发书。"
        />
        <el-descriptions :column="4" border size="small" class="detail-desc">
          <el-descriptions-item label="批次号">{{ detail.batchNo }}</el-descriptions-item>
          <el-descriptions-item label="学期">{{ detail.semester }}</el-descriptions-item>
          <el-descriptions-item label="截止时间">{{ formatTime(detail.deadline) }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag :type="batchTagType(detail.status)">{{ detail.statusName }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="履约方式">
            <el-tag :type="splitFulfillment ? 'warning' : 'info'" effect="plain">{{ splitFulfillment ? '分次履约' : '旧整笔' }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="预计需求">{{ detail.totalQuantity || 0 }}</el-descriptions-item>
          <el-descriptions-item label="预计旧书">{{ detail.totalUseOldQty || 0 }}</el-descriptions-item>
          <el-descriptions-item label="预计新书现货">{{ detail.totalUseStockQty || 0 }}</el-descriptions-item>
          <el-descriptions-item :label="splitFulfillment ? '预计采购' : '需采购'">{{ detail.totalPurchaseQty || 0 }}</el-descriptions-item>
          <el-descriptions-item v-if="splitFulfillment" label="结算需采购">
            <strong>{{ detail.settledPurchaseQty == null ? '待截止' : detail.settledPurchaseQty + ' 本' }}</strong>
          </el-descriptions-item>
          <el-descriptions-item label="已选书">{{ detail.chosenCount || 0 }} 人</el-descriptions-item>
          <el-descriptions-item label="已缴费">{{ detail.paidCount || 0 }} 人</el-descriptions-item>
          <el-descriptions-item label="已领书">{{ detail.receivedCount || 0 }} 人</el-descriptions-item>
          <el-descriptions-item label="缴费金额">¥{{ formatMoney(detail.paidAmount) }}</el-descriptions-item>
          <el-descriptions-item label="备注" :span="4">{{ detail.remark || '-' }}</el-descriptions-item>
        </el-descriptions>

        <el-tabs v-model="activeTab">
          <el-tab-pane label="征订明细与测算" name="items">
            <div class="tab-toolbar">
              <el-button v-if="detail.status === 0" type="primary" plain @click="openAddItem">添加明细</el-button>
              <el-button v-if="detail.status === 0" type="warning" plain @click="handleRecalculate">重新测算</el-button>
              <span class="toolbar-tip">
                预测优先使用旧书，再用新书现货。分次履约按实际已付书种结算。
              </span>
            </div>
            <el-alert
              v-if="splitFulfillment"
              class="split-alert"
              type="warning"
              :closable="false"
              show-icon
              title="分次履约批次：请在采购与验收中按收货单分次签收"
              description="收到部分教材时可逐笔发放。欠交和补到数量以采购单为准。"
            />
            <el-table v-loading="itemLoading" :data="items" border stripe>
              <el-table-column label="教材" min-width="180">
                <template #default="{ row }">
                  <div class="cell-main">{{ row.textbookTitle }}</div>
                  <div class="cell-sub">{{ row.publisher }} · ISBN {{ row.isbn }}</div>
                </template>
              </el-table-column>
              <el-table-column label="课程 / 班级" min-width="150">
                <template #default="{ row }">
                  <div>{{ row.courseName }}</div>
                  <div class="cell-sub">{{ row.className }}（{{ row.classStudentCount }} 人）</div>
                </template>
              </el-table-column>
              <el-table-column label="需求" width="96" align="center">
                <template #default="{ row }">
                  <el-input-number
                    v-if="detail.status === 0"
                    v-model="row.quantity"
                    :min="1"
                    :max="1000"
                    size="small"
                    controls-position="right"
                    style="width: 88px"
                    @change="(v) => changeQuantity(row, v)"
                  />
                  <span v-else>{{ row.quantity }}</span>
                </template>
              </el-table-column>
              <el-table-column prop="useOldQty" label="旧书满足" width="84" align="center" />
              <el-table-column prop="useStockQty" label="新书库存" width="84" align="center" />
              <el-table-column prop="purchaseQty" :label="splitFulfillment ? '预计采购' : '需采购'" width="90" align="center" />
              <el-table-column v-if="splitFulfillment" label="结算需采购" width="105" align="center">
                <template #default="{ row }">{{ row.settledPurchaseQty ?? '待截止' }}</template>
              </el-table-column>
              <el-table-column label="单价" width="86" align="right">
                <template #default="{ row }">¥{{ formatMoney(row.unitPrice) }}</template>
              </el-table-column>
              <el-table-column label="预计金额" width="100" align="right">
                <template #default="{ row }">¥{{ formatMoney(row.amount) }}</template>
              </el-table-column>
              <el-table-column label="库存（新/旧可用）" width="130" align="center">
                <template #default="{ row }">
                  {{ row.newAvailable }} / {{ row.usedAvailable }}
                </template>
              </el-table-column>
              <el-table-column label="选书情况" width="120" align="center">
                <template #default="{ row }">
                  新 {{ row.newChosenCount || 0 }} / 旧 {{ row.oldChosenCount || 0 }}
                </template>
              </el-table-column>
              <el-table-column label="状态" width="88" align="center">
                <template #default="{ row }">
                  <el-tag :type="itemTagType(row.status)">{{ row.statusName }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="操作" width="150" fixed="right">
                <template #default="{ row }">
                  <el-button
                    v-if="detail.status === 0"
                    type="danger"
                    link
                    @click="handleRemoveItem(row)"
                  >删除</el-button>
                  <span
                    v-if="splitFulfillment && detail.status === 2 && row.status === 1 && row.settledPurchaseQty > 0"
                    class="split-tip"
                  >分次签收</span>
                  <el-button
                    v-else-if="!splitFulfillment && [1, 2].includes(detail.status) && row.status === 1 && row.purchaseQty > 0"
                    type="primary"
                    link
                    @click="handleStockIn(row)"
                  >确认到货</el-button>
                </template>
              </el-table-column>
            </el-table>
          </el-tab-pane>

          <el-tab-pane label="学生选书与发放" name="students">
            <div class="tab-toolbar">
              <el-select v-model="studentQuery.payStatus" clearable placeholder="缴费状态" style="width: 130px" @change="loadStudents">
                <el-option label="未缴费" :value="0" />
                <el-option label="已缴费" :value="1" />
              </el-select>
              <el-select v-model="studentQuery.receiveStatus" clearable placeholder="领书状态" style="width: 130px" @change="loadStudents">
                <el-option label="未领取" :value="0" />
                <el-option label="已领取" :value="1" />
              </el-select>
              <el-select v-model="studentQuery.bookType" clearable placeholder="书籍类型" style="width: 130px" @change="loadStudents">
                <el-option label="新书" :value="1" />
                <el-option label="旧书" :value="2" />
              </el-select>
              <el-button type="primary" :loading="delivering" :disabled="delivering || !canIssue(detail)" @click="handleDeliverBatch">批量发放已缴费</el-button>
              <span class="toolbar-tip">{{ splitFulfillment && detail.status === 1 ? '请先截止并结算，再发放教材。' : '批量操作处理全批待领订单，任一笔失败则全部撤销。部分到货时请逐笔发放。' }}</span>
            </div>
            <el-alert
              v-if="batchResult"
              class="batch-result"
              :type="batchResult.type"
              :title="batchResult.title"
              :description="batchResult.message"
              :closable="false"
              show-icon
            />
            <el-table v-loading="studentLoading" :data="students" border stripe>
              <el-table-column prop="studentName" label="学生" width="110" />
              <el-table-column prop="studentUsername" label="学号" width="120" />
              <el-table-column prop="className" label="班级" width="140" show-overflow-tooltip />
              <el-table-column prop="textbookTitle" label="教材" min-width="170" show-overflow-tooltip />
              <el-table-column label="类型" width="76" align="center">
                <template #default="{ row }">
                  <el-tag :type="row.bookType === 2 ? 'warning' : 'primary'">{{ row.bookTypeName }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="缴费" width="90" align="center">
                <template #default="{ row }">
                  <el-tag :type="row.payStatus === 1 ? 'success' : 'info'">{{ row.payStatusName }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="实缴" width="90" align="right">
                <template #default="{ row }">¥{{ formatMoney(row.payAmount) }}</template>
              </el-table-column>
              <el-table-column label="领书" width="90" align="center">
                <template #default="{ row }">
                  <el-tag :type="row.receiveStatus === 1 ? 'success' : 'info'">{{ row.receiveStatusName }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="操作" width="100" fixed="right">
                <template #default="{ row }">
                  <el-button
                    v-if="canIssue(detail, row)"
                    type="primary"
                    link
                    @click="handleDeliver(row)"
                  >发放</el-button>
                  <span v-else-if="row.afterSaleStatus">{{ row.afterSaleStatus === 2 ? '已退款' : '退款中' }}</span>
                  <span v-else>-</span>
                </template>
              </el-table-column>
            </el-table>
          </el-tab-pane>
        </el-tabs>
      </div>
      <template #footer>
        <el-button v-if="splitFulfillment" type="primary" plain @click="goProcurement(detail)">查看结算</el-button>
        <el-button @click="detailVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 草稿追加明细 -->
    <el-dialog v-model="addItemVisible" title="添加征订明细" width="820px" destroy-on-close>
      <el-table v-loading="candidateLoading" :data="candidates" border height="320">
        <el-table-column prop="courseName" label="课程" min-width="120" />
        <el-table-column prop="textbookTitle" label="教材" min-width="160" show-overflow-tooltip />
        <el-table-column prop="className" label="班级" min-width="120" />
        <el-table-column prop="studentCount" label="预计人数" width="86" align="center" />
        <el-table-column label="操作" width="100" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link @click="handleAddItem(row)">加入</el-button>
          </template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button @click="addItemVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/utils/request'
import { canIssue } from '@/utils/phase2'
import { describeBatchDeliverySuccess, describeBatchDeliveryFailure } from '@/utils/batchDelivery'

const router = useRouter()
const splitFulfillment = computed(() => Number(detail.value?.flowMode) === 1)

const BATCH_STATUS = [
  { value: 0, label: '草稿' },
  { value: 1, label: '征订中' },
  { value: 2, label: '已截止' },
  { value: 3, label: '已完成' }
]

const loading = ref(false)
const list = ref([])
const total = ref(0)
const query = reactive({ status: null, semester: '', keyword: '', page: 1, size: 10 })

const createVisible = ref(false)
const submitting = ref(false)
const candidateLoading = ref(false)
const candidates = ref([])
const createForm = reactive({ batchName: '', semester: '', deadline: '', remark: '', selectionIds: [] })

const detailVisible = ref(false)
const detail = ref(null)
const activeTab = ref('items')
const itemLoading = ref(false)
const items = ref([])

const studentLoading = ref(false)
const students = ref([])
const studentQuery = reactive({ payStatus: null, receiveStatus: null, bookType: null })
const delivering = ref(false)
const batchResult = ref(null)

const addItemVisible = ref(false)

const detailTitle = computed(() =>
  detail.value ? `征订批次详情 · ${detail.value.batchName}` : '征订批次详情'
)

function batchTagType(status) {
  return { 0: 'info', 1: 'primary', 2: 'warning', 3: 'success' }[status] || 'info'
}

function itemTagType(status) {
  return { 0: 'info', 1: 'primary', 2: 'warning', 3: 'success' }[status] || 'info'
}

function formatTime(value) {
  return value ? String(value).replace('T', ' ').slice(0, 16) : '-'
}

function formatMoney(value) {
  return value == null ? '0.00' : Number(value).toFixed(2)
}

async function fetchList() {
  loading.value = true
  try {
    const data = await request.get('/admin/order-batches', {
      params: {
        status: query.status ?? undefined,
        semester: query.semester?.trim() || undefined,
        keyword: query.keyword?.trim() || undefined,
        page: query.page,
        size: query.size
      }
    })
    list.value = data.list || []
    total.value = data.total || 0
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  query.page = 1
  fetchList()
}

function handleReset() {
  query.status = null
  query.semester = ''
  query.keyword = ''
  query.page = 1
  fetchList()
}

function handleSizeChange() {
  query.page = 1
  fetchList()
}

// ---------------------------------------------------------------- 新建

function openCreate() {
  createForm.batchName = ''
  createForm.semester = query.semester?.trim() || ''
  createForm.deadline = ''
  createForm.remark = ''
  createForm.selectionIds = []
  candidates.value = []
  createVisible.value = true
  if (createForm.semester) {
    loadCandidates()
  }
}

async function loadCandidates() {
  const semester = createForm.semester?.trim()
  if (!semester) {
    candidates.value = []
    return
  }
  candidateLoading.value = true
  try {
    candidates.value = (await request.get('/admin/order-batches/options/selections', {
      params: { semester }
    })) || []
  } catch {
    candidates.value = []
  } finally {
    candidateLoading.value = false
  }
}

function onCandidateSelect(rows) {
  createForm.selectionIds = rows.map((r) => r.id)
}

async function submitCreate() {
  if (!createForm.batchName.trim()) {
    ElMessage.warning('请填写批次名称')
    return
  }
  if (!createForm.semester.trim()) {
    ElMessage.warning('请填写学期')
    return
  }
  if (!createForm.deadline) {
    ElMessage.warning('请选择缴费截止时间')
    return
  }
  if (!createForm.selectionIds.length) {
    ElMessage.warning('请至少勾选一条选用申请')
    return
  }
  submitting.value = true
  try {
    const res = await request.post('/admin/order-batches', {
      batchName: createForm.batchName.trim(),
      semester: createForm.semester.trim(),
      deadline: createForm.deadline,
      remark: createForm.remark.trim() || null,
      selectionIds: createForm.selectionIds
    })
    ElMessage.success('批次已创建并完成测算')
    createVisible.value = false
    fetchList()
    await openDetailById(res.id)
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    submitting.value = false
  }
}

// ---------------------------------------------------------------- 详情

async function openDetail(row) {
  await openDetailById(row.id)
}

async function openDetailById(id) {
  detailVisible.value = true
  batchResult.value = null
  activeTab.value = 'items'
  itemLoading.value = true
  try {
    detail.value = await request.get(`/admin/order-batches/${id}`)
    if (detail.value && detail.value.flowMode == null) {
      const row = list.value.find(item => String(item.id) === String(id))
      if (row?.flowMode != null) detail.value.flowMode = row.flowMode
    }
    await loadItems()
    await loadStudents()
  } catch {
    detailVisible.value = false
  } finally {
    itemLoading.value = false
  }
}

async function loadItems() {
  if (!detail.value) return
  itemLoading.value = true
  try {
    items.value = (await request.get(`/admin/order-batches/${detail.value.id}/items`)) || []
  } catch {
    items.value = []
  } finally {
    itemLoading.value = false
  }
}

async function loadStudents() {
  if (!detail.value) return
  studentLoading.value = true
  try {
    students.value = (await request.get(`/admin/order-batches/${detail.value.id}/students`, {
      params: {
        payStatus: studentQuery.payStatus ?? undefined,
        receiveStatus: studentQuery.receiveStatus ?? undefined,
        bookType: studentQuery.bookType ?? undefined
      }
    })) || []
  } catch {
    students.value = []
  } finally {
    studentLoading.value = false
  }
}

async function refreshDetail() {
  if (!detail.value) return
  const previousFlowMode = detail.value.flowMode
  detail.value = await request.get(`/admin/order-batches/${detail.value.id}`)
  if (detail.value && detail.value.flowMode == null && previousFlowMode != null) {
    detail.value.flowMode = previousFlowMode
  }
  await loadItems()
  await loadStudents()
  fetchList()
}

function goProcurement(row) {
  if (!row?.id) return
  router.push({ path: '/admin/procurement', query: { batchId: row.id } })
}

// ---------------------------------------------------------------- 明细操作

async function changeQuantity(row, value) {
  if (value == null) return
  try {
    await request.put(`/admin/order-batches/${detail.value.id}/items/${row.id}`, { quantity: value })
    ElMessage.success('需求数量已更新并重新测算')
    await refreshDetail()
  } catch {
    await loadItems()
  }
}

async function handleRemoveItem(row) {
  try {
    await ElMessageBox.confirm(`确定删除《${row.textbookTitle}》这条明细吗？`, '提示', {
      confirmButtonText: '删除',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await request.delete(`/admin/order-batches/${detail.value.id}/items/${row.id}`)
    ElMessage.success('明细已删除')
    await refreshDetail()
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

async function handleRecalculate() {
  try {
    await request.post(`/admin/order-batches/${detail.value.id}/recalculate`)
    ElMessage.success('已按当前库存重新测算')
    await refreshDetail()
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

async function openAddItem() {
  candidateLoading.value = true
  addItemVisible.value = true
  try {
    candidates.value = (await request.get('/admin/order-batches/options/selections', {
      params: { semester: detail.value.semester }
    })) || []
  } catch {
    candidates.value = []
  } finally {
    candidateLoading.value = false
  }
}

async function handleAddItem(row) {
  try {
    await request.post(`/admin/order-batches/${detail.value.id}/items`, { selectionId: row.id })
    ElMessage.success('明细已添加')
    addItemVisible.value = false
    await refreshDetail()
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

async function handleStockIn(row) {
  if (splitFulfillment.value) {
    ElMessage.info('分次履约批次请在采购与验收中按收货单分次签收')
    return
  }
  try {
    await request.post(`/admin/order-batches/${detail.value.id}/items/${row.id}/stock-in`)
    ElMessage.success('已确认到货')
    await refreshDetail()
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

// ---------------------------------------------------------------- 状态流转

async function confirmAction(message, url, successText) {
  try {
    await ElMessageBox.confirm(message, '提示', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await request.post(url)
    ElMessage.success(successText)
    if (detailVisible.value) {
      await refreshDetail()
    } else {
      fetchList()
    }
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

function handlePublish(row) {
  confirmAction(
    row.flowMode === 1 ? `发布「${row.batchName}」后学生可以选书，截止结算时才会按已付需求分配新书。确认发布吗？`
      : `发布后将按测算结果预占库存，学生可以开始选书和缴费。确定发布「${row.batchName}」吗？`,
    `/admin/order-batches/${row.id}/publish`,
    row.flowMode === 1 ? '书单已发布，等待学生确认' : '批次已发布，库存已预占'
  )
}

function handleClose(row) {
  confirmAction(
    row.flowMode === 1 ? `截止「${row.batchName}」将冻结实付需求并释放未付款名额，确认截止吗？`
      : `截止后学生将不能继续选书和缴费。确定截止「${row.batchName}」吗？`,
    `/admin/order-batches/${row.id}/close`,
    '批次已截止'
  )
}

function handleFinish(row) {
  confirmAction(
    row.flowMode === 1 ? `请确认教材已领清、欠交与需求单都已处理。完成「${row.batchName}」吗？`
      : `请确认采购教材已全部到货入库、已缴费学生都已领书。完成「${row.batchName}」后将释放未使用的库存预占，确定完成吗？`,
    `/admin/order-batches/${row.id}/finish`,
    '批次已完成'
  )
}

async function handleDelete(row) {
  try {
    await ElMessageBox.confirm(`确定删除草稿批次「${row.batchName}」吗？`, '提示', {
      confirmButtonText: '删除',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await request.delete(`/admin/order-batches/${row.id}`)
    ElMessage.success('批次已删除')
    fetchList()
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

// ---------------------------------------------------------------- 发放

async function handleDeliver(row) {
  try {
    await request.post(`/admin/order-batches/students/${row.id}/deliver`)
    ElMessage.success('已发放')
    await refreshDetail()
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

async function handleDeliverBatch() {
  if (delivering.value || !detail.value) return
  const batchId = detail.value.id
  delivering.value = true
  try {
    const res = await request.post(`/admin/order-batches/${batchId}/deliver`)
    batchResult.value = describeBatchDeliverySuccess(res)
    if (batchResult.value.type === 'success') {
      ElMessage.success(`批量发放成功：本次成功发放 ${batchResult.value.successCount} 本`)
    }
  } catch (error) {
    // 失败提示由请求拦截器弹出，这里保留可见的整批结果供核对
    batchResult.value = describeBatchDeliveryFailure(error)
  } finally {
    try {
      if (detail.value && detail.value.id === batchId) {
        await refreshDetail()
      }
    } catch {
      // 明细刷新失败时保留批量发放结果，拦截器会提示刷新错误
    } finally {
      delivering.value = false
    }
  }
}

onMounted(fetchList)
</script>

<style scoped>
.pager {
  margin-top: 14px;
  display: flex;
  justify-content: flex-end;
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
.calc-line {
  font-size: 14px;
  color: #303133;
}
.calc-line .sep {
  margin: 0 6px;
  color: #c0c4cc;
}
.calc-line .old {
  color: #e6a23c;
}
.calc-line .new {
  color: #409eff;
}
.calc-line .buy {
  color: #f56c6c;
  font-weight: 600;
}
.candidate-box {
  width: 100%;
}
.candidate-tip {
  color: #909399;
  font-size: 12px;
  margin: 4px 0;
}
.detail-desc {
  margin-bottom: 12px;
}
.split-alert {
  margin-bottom: 12px;
}
.split-tip {
  color: #e6a23c;
  font-size: 12px;
}
.batch-result {
  margin-bottom: 10px;
}
.tab-toolbar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 10px;
}
.toolbar-tip {
  color: #909399;
  font-size: 12px;
}
</style>
