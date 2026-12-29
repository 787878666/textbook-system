<template>
  <div class="page-card">
    <el-card shadow="never">
      <div class="stats-row">
        <div class="stat-item">
          <span class="stat-label">全部申报</span>
          <strong class="stat-value">{{ stats.total }}</strong>
        </div>
        <div class="stat-item stat-pending">
          <span class="stat-label">待审核</span>
          <strong class="stat-value">{{ stats.pending }}</strong>
        </div>
        <div class="stat-item stat-approved">
          <span class="stat-label">已通过</span>
          <strong class="stat-value">{{ stats.approved }}</strong>
        </div>
        <div class="stat-item stat-rejected">
          <span class="stat-label">已驳回</span>
          <strong class="stat-value">{{ stats.rejected }}</strong>
        </div>
        <div class="stat-item stat-withdrawn">
          <span class="stat-label">已撤回</span>
          <strong class="stat-value">{{ stats.withdrawn }}</strong>
        </div>
      </div>

      <el-form :inline="true" :model="query" @submit.prevent>
        <el-form-item label="状态">
          <el-select v-model="query.status" clearable placeholder="全部" style="width: 130px" @change="handleSearch">
            <el-option v-for="s in STATUS_OPTIONS" :key="s.value" :label="s.label" :value="s.value" />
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
            placeholder="课程 / 教材 / 教师 / 班级"
            style="width: 240px"
            @keyup.enter="handleSearch"
            @clear="handleSearch"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="handleSearch">查询</el-button>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>

      <div class="batch-toolbar">
        <span class="selected-tip">已选择 <strong>{{ selectedRows.length }}</strong> 条待审核申报</span>
        <div>
          <el-button type="success" plain :disabled="selectedRows.length === 0" @click="openBatchReview(1)">
            批量通过
          </el-button>
          <el-button type="danger" plain :disabled="selectedRows.length === 0" @click="openBatchReview(2)">
            批量驳回
          </el-button>
        </div>
      </div>

      <el-table ref="tableRef" v-loading="loading" :data="list" border stripe @selection-change="handleSelectionChange">
        <el-table-column type="selection" width="46" :selectable="canSelectRow" />
        <el-table-column label="申报课程" width="115">
          <template #default="{ row }">
            <div class="cell-main">{{ row.courseName }}</div>
            <div class="cell-sub">{{ row.courseCode }} · {{ row.courseCollege || '-' }}</div>
          </template>
        </el-table-column>
        <el-table-column label="选用教材" width="130">
          <template #default="{ row }">
            <div class="cell-main">{{ row.textbookTitle }}</div>
            <div class="cell-sub">{{ row.publisher }} · ISBN {{ row.isbn }}</div>
            <div class="cell-sub">{{ row.bookRoleName || '-' }} · {{ row.acceptOldEditionName || '-' }}</div>
          </template>
        </el-table-column>
        <el-table-column label="申报教师" width="88">
          <template #default="{ row }">
            <div>{{ row.teacherName }}</div>
            <div class="cell-sub">{{ row.teacherUsername }}</div>
          </template>
        </el-table-column>
        <el-table-column label="用书班级" width="108">
          <template #default="{ row }">
            <div>{{ row.className }}</div>
            <div class="cell-sub">{{ row.classNo }} · {{ row.classStudentCount }} 人</div>
          </template>
        </el-table-column>
        <el-table-column prop="semester" label="学期" width="115" />
        <el-table-column prop="studentCount" label="人数" width="62" align="center" />
        <el-table-column label="提交时间" width="130">
          <template #default="{ row }">{{ formatTime(row.submitTime) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="88" align="center">
          <template #default="{ row }">
            <el-tag :type="statusTagType(row.status)">{{ row.statusName }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="审核意见" width="85" show-overflow-tooltip>
          <template #default="{ row }">{{ reviewSummary(row) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="160" fixed="right">
          <template #default="{ row }">
            <el-button v-if="row.status === 0" type="primary" link @click="openReview(row)">审核</el-button>
            <el-button type="primary" link @click="openDetail(row)">详情</el-button>
            <el-button type="info" link @click="openHistory(row)">审核记录</el-button>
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

    <el-dialog v-model="reviewVisible" title="教材选用审核" width="620px" destroy-on-close>
      <el-alert
        v-if="currentRow"
        :title="`${currentRow.teacherName} 申报：${currentRow.courseName} 选用《${currentRow.textbookTitle}》`"
        type="info"
        :closable="false"
        show-icon
        class="review-info"
      />
      <el-form label-width="92px">
        <el-form-item label="审核结果" required>
          <el-radio-group v-model="reviewForm.result" @change="reviewForm.commentError = ''">
            <el-radio :value="1">通过</el-radio>
            <el-radio :value="2">驳回</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item :label="reviewForm.result === 2 ? '驳回原因' : '审核意见'" :required="reviewForm.result === 2">
          <el-input
            v-model="reviewForm.comment"
            type="textarea"
            :rows="4"
            maxlength="500"
            show-word-limit
            :placeholder="reviewForm.result === 2 ? '请说明需要修改的内容' : '选填，如：同意选用'"
            @input="reviewForm.commentError = ''"
          />
          <div v-if="reviewForm.commentError" class="form-error">{{ reviewForm.commentError }}</div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="reviewVisible = false">取消</el-button>
        <el-button
          :type="reviewForm.result === 1 ? 'success' : 'danger'"
          :loading="submitting"
          @click="submitReview"
        >
          {{ reviewForm.result === 1 ? '确认通过' : '确认驳回' }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="batchVisible" title="批量审核" width="620px" destroy-on-close>
      <el-alert
        :title="`已选择 ${batchIds.length} 条待审核申报`"
        type="info"
        :closable="false"
        show-icon
        class="review-info"
      />
      <el-form label-width="92px">
        <el-form-item label="审核结果" required>
          <el-radio-group v-model="batchForm.result" @change="batchForm.commentError = ''">
            <el-radio :value="1">通过</el-radio>
            <el-radio :value="2">驳回</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item :label="batchForm.result === 2 ? '驳回原因' : '审核意见'" :required="batchForm.result === 2">
          <el-input
            v-model="batchForm.comment"
            type="textarea"
            :rows="4"
            maxlength="500"
            show-word-limit
            :placeholder="batchForm.result === 2 ? '请说明需要修改的内容' : '选填，如：批量审核通过'"
            @input="batchForm.commentError = ''"
          />
          <div v-if="batchForm.commentError" class="form-error">{{ batchForm.commentError }}</div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="batchVisible = false">取消</el-button>
        <el-button
          :type="batchForm.result === 1 ? 'success' : 'danger'"
          :loading="batchSubmitting"
          @click="submitBatchReview"
        >
          {{ batchForm.result === 1 ? `确认通过 ${batchIds.length} 条` : `确认驳回 ${batchIds.length} 条` }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="detailVisible" title="申报详情" width="780px">
      <el-descriptions v-if="detail" :column="2" border>
        <el-descriptions-item label="申报课程">{{ detail.courseName }}（{{ detail.courseCode }}）</el-descriptions-item>
        <el-descriptions-item label="申报状态">
          <el-tag :type="statusTagType(detail.status)">{{ detail.statusName }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="申报教师">{{ detail.teacherName }}（{{ detail.teacherUsername }}）</el-descriptions-item>
        <el-descriptions-item label="所属院系">{{ detail.teacherCollege || '-' }}</el-descriptions-item>
        <el-descriptions-item label="选用教材">{{ detail.textbookTitle }}</el-descriptions-item>
        <el-descriptions-item label="书号">{{ detail.isbn }}</el-descriptions-item>
        <el-descriptions-item label="出版社">{{ detail.publisher }}</el-descriptions-item>
        <el-descriptions-item label="版次">{{ detail.edition || '-' }}</el-descriptions-item>
        <el-descriptions-item label="作者">{{ detail.textbookAuthor || '-' }}</el-descriptions-item>
        <el-descriptions-item label="教材定价">¥{{ formatMoney(detail.price) }}</el-descriptions-item>
        <el-descriptions-item label="用书班级">{{ detail.className }}（{{ detail.classNo }}）</el-descriptions-item>
        <el-descriptions-item label="学期">{{ detail.semester }}</el-descriptions-item>
        <el-descriptions-item label="预计人数">{{ detail.studentCount }} 人</el-descriptions-item>
        <el-descriptions-item label="最晚用书日">{{ detail.latestUseDate || '-' }}</el-descriptions-item>
        <el-descriptions-item label="教材性质">{{ detail.bookRoleName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="旧版要求">{{ detail.acceptOldEditionName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="提交时间">{{ formatTime(detail.submitTime) }}</el-descriptions-item>
        <el-descriptions-item label="选用理由" :span="2">{{ detail.reason || '-' }}</el-descriptions-item>
        <el-descriptions-item label="最近审核" :span="2">
          {{ detail.latestReviewId ? `${detail.latestReviewerName || '-'} · ${detail.latestReviewResultName} · ${formatTime(detail.latestReviewTime)} · ${detail.latestReviewComment || '无意见'}` : '尚未审核' }}
        </el-descriptions-item>
      </el-descriptions>
    </el-dialog>

    <el-dialog v-model="historyVisible" title="审核记录" width="700px">
      <div class="history-title">{{ historyTitle }}</div>
      <el-table v-loading="historyLoading" :data="reviews" border>
        <el-table-column label="审核时间" width="170">
          <template #default="{ row }">{{ formatTime(row.reviewTime) }}</template>
        </el-table-column>
        <el-table-column prop="reviewerName" label="审核人" width="100" />
        <el-table-column label="结果" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="row.result === 1 ? 'success' : 'danger'">{{ row.resultName }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="comment" label="审核意见" min-width="220">
          <template #default="{ row }">{{ row.comment || '-' }}</template>
        </el-table-column>
      </el-table>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import request from '@/utils/request'

const STATUS_OPTIONS = [
  { value: 0, label: '待审核' },
  { value: 1, label: '已通过' },
  { value: 2, label: '已驳回' },
  { value: 3, label: '已撤回' }
]

const loading = ref(false)
const list = ref([])
const total = ref(0)
const stats = reactive({ total: 0, pending: 0, approved: 0, rejected: 0, withdrawn: 0 })
const query = reactive({ status: null, semester: '', keyword: '', page: 1, size: 10 })

const reviewVisible = ref(false)
const submitting = ref(false)
const currentRow = ref(null)
const reviewForm = reactive({ result: 1, comment: '', commentError: '' })

const tableRef = ref()
const selectedRows = ref([])
const batchVisible = ref(false)
const batchSubmitting = ref(false)
const batchIds = ref([])
const batchForm = reactive({ result: 1, comment: '', commentError: '' })

const detailVisible = ref(false)
const detail = ref(null)

const historyVisible = ref(false)
const historyLoading = ref(false)
const reviews = ref([])
const historyTitle = ref('')

function statusTagType(status) {
  return { 0: 'warning', 1: 'success', 2: 'danger', 3: 'info' }[status] || 'info'
}

function formatTime(value) {
  return value ? String(value).replace('T', ' ').slice(0, 16) : '-'
}

function formatMoney(value) {
  return value == null ? '0.00' : Number(value).toFixed(2)
}

function reviewSummary(row) {
  if (row.status === 2) return row.latestReviewComment || '未填写意见'
  if (row.status === 1) return row.latestReviewComment || '审核通过'
  return '-'
}

async function fetchList() {
  loading.value = true
  try {
    const data = await request.get('/admin/selections', {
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
    selectedRows.value = []
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    loading.value = false
  }
}

async function fetchStats() {
  try {
    const data = await request.get('/admin/selections/stats')
    Object.assign(stats, {
      total: data.total || 0,
      pending: data.pending || 0,
      approved: data.approved || 0,
      rejected: data.rejected || 0,
      withdrawn: data.withdrawn || 0
    })
  } catch {
    // 错误提示由请求拦截器统一处理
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

function canSelectRow(row) {
  return row.status === 0
}

function handleSelectionChange(rows) {
  selectedRows.value = rows || []
}

function openBatchReview(result) {
  if (selectedRows.value.length === 0) return
  batchIds.value = selectedRows.value.map((row) => row.id)
  batchForm.result = result
  batchForm.comment = ''
  batchForm.commentError = ''
  batchVisible.value = true
}

async function submitBatchReview() {
  if (batchIds.value.length === 0) return
  if (batchForm.result === 2 && !batchForm.comment.trim()) {
    batchForm.commentError = '批量驳回时必须填写原因'
    return
  }
  batchSubmitting.value = true
  try {
    const data = await request.post('/admin/selections/batch-review', {
      ids: batchIds.value,
      result: batchForm.result,
      comment: batchForm.comment.trim() || null
    })
    ElMessage.success(`已批量${batchForm.result === 1 ? '通过' : '驳回'} ${data.successCount} 条申报`)
    batchVisible.value = false
    tableRef.value?.clearSelection()
    selectedRows.value = []
    await Promise.all([fetchList(), fetchStats()])
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    batchSubmitting.value = false
  }
}

async function openDetail(row) {
  try {
    detail.value = await request.get(`/admin/selections/${row.id}`)
    detailVisible.value = true
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

function openReview(row) {
  currentRow.value = row
  reviewForm.result = 1
  reviewForm.comment = ''
  reviewForm.commentError = ''
  reviewVisible.value = true
}

async function submitReview() {
  if (!currentRow.value) return
  if (reviewForm.result === 2 && !reviewForm.comment.trim()) {
    reviewForm.commentError = '驳回时必须填写原因'
    return
  }
  submitting.value = true
  try {
    await request.post(`/admin/selections/${currentRow.value.id}/review`, {
      result: reviewForm.result,
      comment: reviewForm.comment.trim() || null
    })
    ElMessage.success(reviewForm.result === 1 ? '审核已通过' : '申报已驳回')
    reviewVisible.value = false
    fetchList()
    fetchStats()
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    submitting.value = false
  }
}

async function openHistory(row) {
  historyTitle.value = `${row.teacherName} · ${row.courseName} ·《${row.textbookTitle}》`
  reviews.value = []
  historyVisible.value = true
  historyLoading.value = true
  try {
    reviews.value = (await request.get(`/admin/selections/${row.id}/reviews`)) || []
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    historyLoading.value = false
  }
}

onMounted(() => {
  fetchList()
  fetchStats()
})
</script>

<style scoped>
.stats-row {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  padding-bottom: 16px;
  margin-bottom: 16px;
  border-bottom: 1px solid #ebeef5;
}
.stat-item {
  display: flex;
  flex-direction: column;
  gap: 5px;
  min-width: 0;
  padding: 0 20px;
  border-left: 1px solid #ebeef5;
}
.stat-item:first-child {
  padding-left: 0;
  border-left: none;
}
.stat-label {
  color: #909399;
  font-size: 13px;
  line-height: 18px;
}
.stat-value {
  color: #303133;
  font-size: 25px;
  font-weight: 600;
  line-height: 30px;
}
.stat-pending .stat-value {
  color: #d48806;
}
.stat-approved .stat-value {
  color: #389e0d;
}
.stat-rejected .stat-value {
  color: #cf1322;
}
.stat-withdrawn .stat-value {
  color: #7a7f87;
}
.batch-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  min-height: 36px;
  margin-bottom: 12px;
}
.selected-tip {
  color: #606266;
  font-size: 13px;
}
.selected-tip strong {
  color: #409eff;
  font-size: 15px;
}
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
.review-info {
  margin-bottom: 18px;
}
.form-error {
  margin-top: 4px;
  color: #f56c6c;
  font-size: 12px;
  line-height: 18px;
}
.history-title {
  margin-bottom: 12px;
  color: #606266;
  font-size: 14px;
}
</style>
