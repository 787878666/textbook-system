<template>
  <div class="cases-page">
    <el-card shadow="never" class="block">
      <template #header>
        <div class="head-row">
          <div>
            <div class="head-title">我的需求</div>
            <div class="head-tip">选书、教材缺失、错版或破损等问题可在此提交并跟踪处理进度</div>
          </div>
          <div class="head-actions">
            <el-button :loading="loading" @click="loadCases">刷新</el-button>
            <el-button type="primary" @click="openCreate">新建需求</el-button>
          </div>
        </div>
      </template>

      <el-alert
        v-if="error"
        class="state-alert"
        :type="hasData ? 'warning' : 'error'"
        :title="hasData ? '需求列表刷新失败，当前显示上次结果' : '需求列表加载失败'"
        :closable="false"
        show-icon
      >
        <div class="alert-body">
          <span>{{ errorMessage }}</span>
          <el-button size="small" type="primary" plain :loading="loading" @click="loadCases">重试</el-button>
        </div>
      </el-alert>

      <div class="table-wrap">
        <el-table v-loading="loading" :data="list" border stripe :empty-text="emptyText">
          <el-table-column label="单号" width="150">
            <template #default="{ row }">
              <div class="cell-main">{{ row.caseNo || `#${row.id}` }}</div>
              <div class="cell-sub">{{ formatDateTime(row.createdAt) }}</div>
            </template>
          </el-table-column>
          <el-table-column label="类别" width="125">
            <template #default="{ row }">
              <el-tag size="small" effect="plain">{{ row.categoryName || categoryLabel(row.category) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="需求" min-width="230">
            <template #default="{ row }">
              <div class="cell-main">{{ row.title }}</div>
              <div class="cell-sub desc-preview">{{ row.description }}</div>
            </template>
          </el-table-column>
          <el-table-column label="课程 / 关联" min-width="150">
            <template #default="{ row }">
              <div>{{ row.courseName || '-' }}</div>
              <div class="cell-sub">{{ contextSummary(row) }}</div>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="110" align="center">
            <template #default="{ row }">
              <el-tag :type="statusTagType(row.status)">{{ row.statusName || statusLabel(row.status) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="更新时间" width="140">
            <template #default="{ row }">{{ formatDateTime(row.updatedAt) }}</template>
          </el-table-column>
          <el-table-column label="操作" width="86" fixed="right">
            <template #default="{ row }">
              <el-button type="primary" link @click="openDetail(row)">查看</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </el-card>

    <el-dialog v-model="createVisible" title="新建需求" width="680px" class="case-dialog" :close-on-click-modal="false" destroy-on-close>
      <el-alert
        v-if="contextError"
        class="state-alert"
        type="warning"
        :closable="false"
        show-icon
        title="选书信息加载失败，关联课程/明细选项暂不可用"
      >
        <div class="alert-body">
          <span>仍可直接填写需求内容提交。</span>
          <el-button size="small" type="primary" plain :loading="contextLoading" @click="loadContexts">重试加载关联选项</el-button>
        </div>
      </el-alert>
      <el-form label-width="90px" @submit.prevent>
        <el-form-item label="需求类别" required>
          <el-select v-model="createForm.category" placeholder="请选择类别" style="width: 100%">
            <el-option v-for="item in CASE_CATEGORIES" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="关联范围" required>
          <el-select
            v-model="createForm.contextKey"
            clearable
            filterable
            :loading="contextLoading"
            placeholder="请选择课程、购书明细或已选记录"
            style="width: 100%"
          >
            <el-option v-for="item in contextOptions" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
          <div class="form-tip">补订时优先选具体购书明细。课程还没发布书单时，可以直接选课程。</div>
        </el-form-item>
        <el-form-item label="标题" required>
          <el-input v-model="createForm.title" maxlength="120" show-word-limit placeholder="简要说明遇到的问题" />
        </el-form-item>
        <el-form-item label="详细描述" required>
          <el-input
            v-model="createForm.description"
            type="textarea"
            :rows="5"
            maxlength="1000"
            show-word-limit
            placeholder="请描述教材名称、具体情况与期望处理方式"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="submitting" @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitCreate">提交需求</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="detailVisible" title="需求详情" size="min(760px, 96vw)" destroy-on-close>
      <div v-if="selected" class="detail-body">
        <div class="detail-head">
          <div>
            <div class="detail-title">{{ selected.title }}</div>
            <div class="detail-sub">{{ selected.caseNo || `#${selected.id}` }} · 创建于 {{ formatDateTime(selected.createdAt) }}</div>
          </div>
          <el-tag :type="statusTagType(selected.status)" size="large">{{ selected.statusName || statusLabel(selected.status) }}</el-tag>
        </div>

        <el-descriptions :column="2" border size="small" class="detail-desc">
          <el-descriptions-item label="类别">{{ selected.categoryName || categoryLabel(selected.category) }}</el-descriptions-item>
          <el-descriptions-item label="处理人">{{ selected.assigneeName || '待分配' }}</el-descriptions-item>
          <el-descriptions-item label="课程">{{ selected.courseName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="关联上下文">{{ contextSummary(selected) }}</el-descriptions-item>
          <el-descriptions-item label="更新时间">{{ formatDateTime(selected.updatedAt) }}</el-descriptions-item>
          <el-descriptions-item label="关闭时间">{{ formatDateTime(selected.closedAt) }}</el-descriptions-item>
        </el-descriptions>

        <section class="detail-section">
          <div class="section-label">问题描述</div>
          <div class="section-text">{{ selected.description || '（未填写）' }}</div>
        </section>
        <section class="detail-section">
          <div class="section-label">处理结果</div>
          <div class="section-text">{{ selected.outcome || '暂无处理结果' }}</div>
        </section>
        <section class="detail-section">
          <div class="section-label">解决说明</div>
          <div class="section-text">{{ selected.resolution || '暂无解决说明' }}</div>
        </section>
        <section v-if="selected.teacherReply" class="detail-section reply-box">
          <div class="section-label">教师答复</div>
          <div class="section-text">{{ selected.teacherReply }}</div>
        </section>

        <section class="detail-section">
          <div class="section-label">处理时间线</div>
          <el-timeline v-if="selectedEvents.length" class="event-timeline">
            <el-timeline-item
              v-for="event in selectedEvents"
              :key="event.id ?? `${event.createdAt}-${event.action}`"
              :timestamp="formatDateTime(event.createdAt)"
              placement="top"
            >
              <div class="event-title">{{ event.actionName || event.action || '进度更新' }}<span v-if="event.actorRole" class="event-role">{{ roleLabel(event.actorRole) }}</span></div>
              <div v-if="event.note" class="event-note">{{ event.note }}</div>
            </el-timeline-item>
          </el-timeline>
          <div v-else class="section-text muted">暂无处理记录</div>
        </section>

        <section v-if="selected.status === 'NEED_INFO'" class="action-panel">
          <div class="section-label">补充资料</div>
          <el-input v-model="supplementText" type="textarea" :rows="3" maxlength="1000" show-word-limit placeholder="请补充教务或教师需要的资料" />
          <div class="action-row">
            <el-button type="primary" :loading="actionBusy" :disabled="actionBusy" @click="submitSupplement">提交补充资料</el-button>
          </div>
        </section>

        <section v-if="['RESOLVED', 'REJECTED', 'CLOSED'].includes(selected.status)" class="action-panel">
          <div v-if="selected.status === 'RESOLVED'" class="resolved-row">
            <div>
              <div class="section-label">问题是否已解决？</div>
              <div class="section-text muted">确认后需求将标记为已解决；仍有问题可在下方再次反馈。</div>
            </div>
            <el-button type="success" :loading="actionBusy" :disabled="actionBusy" @click="confirmResolved">确认已解决</el-button>
          </div>
          <div class="section-label">{{ selected.status === 'RESOLVED' ? '再次反馈' : '再次反馈（重新打开）' }}</div>
          <el-input
            v-model="feedbackText"
            type="textarea"
            :rows="3"
            maxlength="1000"
            show-word-limit
            :placeholder="selected.status === 'RESOLVED' ? '如问题仍存在，请说明具体原因' : '请说明需要重新处理的原因'"
          />
          <div class="action-row">
            <el-button type="warning" plain :loading="actionBusy" :disabled="actionBusy" @click="submitFeedback">再次反馈</el-button>
          </div>
        </section>

        <div v-if="['SUBMITTED', 'ACCEPTED'].includes(selected.status)" class="wait-hint">当前需求正在处理中，请耐心等待教务或教师回复。</div>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/utils/request'
import { errorText } from '@/utils/loadErrors'
import {
  CASE_CATEGORIES,
  CASE_CATEGORY_LABELS,
  CASE_STATUS_LABELS,
  buildCaseContextOptions,
  extractList,
  formatDateTime
} from '@/utils/phase2'

const route = useRoute()
const list = ref([])
const loading = ref(false)
const hasData = ref(false)
const error = ref(null)
const errorMessage = computed(() => errorText(error.value) || '加载需求列表失败，请稍后重试')

const cards = ref([])
const contextLoading = ref(false)
const contextError = ref(null)

const createVisible = ref(false)
const submitting = ref(false)
const queryType = typeof route.query.contextType === 'string' ? route.query.contextType : ''
const queryId = typeof route.query.contextId === 'string' ? route.query.contextId : ''
const initialCategory = typeof route.query.category === 'string' && CASE_CATEGORY_LABELS[route.query.category]
  ? route.query.category
  : 'OTHER'
const createForm = reactive({
  category: initialCategory,
  contextKey: queryType && queryId ? `${queryType}:${queryId}` : '',
  title: typeof route.query.title === 'string' ? route.query.title : '',
  description: ''
})

const detailVisible = ref(false)
const selectedId = ref(null)
const selected = ref(null)
const actionBusy = ref(false)
const supplementText = ref('')
const feedbackText = ref('')

const selectedEvents = computed(() => Array.isArray(selected.value?.events) ? selected.value.events : [])

const contextOptions = computed(() => {
  const options = buildCaseContextOptions(cards.value).map(item => ({ ...item, value: `${item.type}:${item.id}` }))
  if (createForm.contextKey && !options.some(item => item.value === createForm.contextKey)) {
    options.unshift({
      type: queryType,
      id: queryId,
      value: createForm.contextKey,
      label: `关联对象：${contextTypeLabel(queryType)} #${queryId}`
    })
  }
  return options
})

const emptyText = computed(() => {
  if (error.value && hasData.value) return '上次成功加载时暂无需求记录'
  if (error.value) return '需求列表加载失败，请点击重试'
  return '还没有提交过需求'
})

function categoryLabel(value) {
  return CASE_CATEGORY_LABELS[value] || value || '-'
}

function statusLabel(value) {
  return CASE_STATUS_LABELS[value] || value || '-'
}

function contextTypeLabel(value) {
  return { COURSE: '课程', ORDER_ITEM: '购书明细', STUDENT_TEXTBOOK: '已选记录' }[value] || value || '关联对象'
}

function statusTagType(status) {
  return {
    SUBMITTED: 'warning',
    ACCEPTED: 'primary',
    NEED_INFO: 'warning',
    RESOLVED: 'success',
    REJECTED: 'danger',
    CLOSED: 'info'
  }[status] || 'info'
}

function roleLabel(role) {
  return { STUDENT: '学生', TEACHER: '教师', ADMIN: '教务' }[role] || role || ''
}

function contextSummary(row) {
  const type = row?.contextType
  const id = row?.contextId
  if (!type && id == null) return '未关联'
  return `${contextTypeLabel(type)} #${id ?? '-'}`
}

async function loadCases() {
  if (loading.value) return
  loading.value = true
  try {
    const data = await request.get('/student/cases')
    list.value = extractList(data)
    hasData.value = true
    error.value = null
    syncSelected()
  } catch (err) {
    error.value = err || new Error('加载需求列表失败')
  } finally {
    loading.value = false
  }
}

function syncSelected() {
  if (selectedId.value == null) return
  const found = list.value.find(item => String(item.id) === String(selectedId.value))
  if (found) selected.value = found
}

async function loadContexts() {
  if (contextLoading.value) return
  contextLoading.value = true
  try {
    const [data, courses] = await Promise.all([
      request.get('/student/purchase/overview'),
      request.get('/student/cases/courses')
    ])
    cards.value = [
      ...extractList(courses),
      ...(Array.isArray(data?.cards) ? data.cards : [])
    ]
    contextError.value = null
  } catch (err) {
    contextError.value = err || new Error('加载选书信息失败')
  } finally {
    contextLoading.value = false
  }
}

function resetCreateForm() {
  createForm.category = 'OTHER'
  createForm.contextKey = ''
  createForm.title = ''
  createForm.description = ''
}

function openCreate() {
  createVisible.value = true
  loadContexts()
}

async function submitCreate() {
  if (submitting.value) return
  const title = createForm.title.trim()
  const description = createForm.description.trim()
  if (!createForm.category) {
    ElMessage.warning('请选择需求类别')
    return
  }
  if (!title) {
    ElMessage.warning('请填写标题')
    return
  }
  if (!description) {
    ElMessage.warning('请填写详细描述')
    return
  }
  const payload = { category: createForm.category, title, description }
  if (!createForm.contextKey) return ElMessage.warning('请选择关联范围')
  if (createForm.contextKey) {
    const index = createForm.contextKey.indexOf(':')
    const type = createForm.contextKey.slice(0, index)
    const rawId = createForm.contextKey.slice(index + 1)
    payload.contextType = type
    payload.contextId = /^\d+$/.test(rawId) ? Number(rawId) : rawId
  }
  submitting.value = true
  try {
    const res = await request.post('/student/cases', payload)
    if (res?.reused) {
      ElMessage.info(`相同问题已合并到原需求单${res.id != null ? ` #${res.id}` : ''}，无需重复提交`)
    } else {
      ElMessage.success('需求已提交，请留意处理进度与站内消息')
    }
    createVisible.value = false
    resetCreateForm()
    selectedId.value = res?.id ?? selectedId.value
    await loadCases()
    if (selectedId.value != null) openDetailById(selectedId.value)
  } catch {
    // 请求拦截器已提示错误，保留表单供修正后重试
  } finally {
    submitting.value = false
  }
}

function openDetail(row) {
  selectedId.value = row?.id ?? null
  selected.value = row || null
  detailVisible.value = true
  supplementText.value = ''
  feedbackText.value = ''
}

function openDetailById(id) {
  const row = list.value.find(item => String(item.id) === String(id))
  if (row) openDetail(row)
}

async function postAction(url, body, successMessage) {
  if (actionBusy.value) return
  actionBusy.value = true
  try {
    await request.post(url, body)
    ElMessage.success(successMessage)
    await loadCases()
    syncSelected()
    return true
  } catch {
    // 请求拦截器已提示错误
    return false
  } finally {
    actionBusy.value = false
  }
}

async function submitSupplement() {
  if (!selected.value) return
  const note = supplementText.value.trim()
  if (!note) {
    ElMessage.warning('请填写需要补充的资料')
    return
  }
  const ok = await postAction(`/student/cases/${selected.value.id}/supplement-info`, { note }, '补充资料已提交')
  if (ok) supplementText.value = ''
}

async function confirmResolved() {
  if (!selected.value || actionBusy.value) return
  try {
    await ElMessageBox.confirm('确认该需求已经解决吗？', '确认已解决', {
      confirmButtonText: '确认已解决', cancelButtonText: '取消', type: 'success'
    })
  } catch {
    return
  }
  await postAction(`/student/cases/${selected.value.id}/confirm`, {}, '已确认解决')
}

async function submitFeedback() {
  if (!selected.value) return
  const note = feedbackText.value.trim()
  if (!note) {
    ElMessage.warning('请填写再次反馈的说明')
    return
  }
  const ok = await postAction(`/student/cases/${selected.value.id}/feedback`, { note }, '反馈已提交，需求已重新打开')
  if (ok) feedbackText.value = ''
}

onMounted(() => {
  loadCases()
  loadContexts()
  if (route.query.create === '1') createVisible.value = true
})
</script>

<style scoped>
.cases-page {
  max-width: 1240px;
}
.block {
  margin-bottom: 16px;
}
.head-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.head-title {
  color: #303133;
  font-size: 16px;
  font-weight: 600;
}
.head-tip {
  color: #909399;
  font-size: 12px;
  margin-top: 3px;
}
.head-actions {
  display: flex;
  gap: 8px;
}
.state-alert {
  margin-bottom: 12px;
}
.alert-body {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.table-wrap {
  width: 100%;
  overflow-x: auto;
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
.desc-preview {
  overflow: hidden;
  text-overflow: ellipsis;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}
.form-tip {
  color: #909399;
  font-size: 12px;
  line-height: 18px;
  margin-top: 4px;
}
.detail-body {
  padding-bottom: 16px;
}
.detail-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 14px;
}
.detail-title {
  color: #303133;
  font-size: 18px;
  font-weight: 600;
  line-height: 26px;
  word-break: break-word;
}
.detail-sub {
  color: #909399;
  font-size: 12px;
  margin-top: 4px;
}
.detail-desc {
  margin-bottom: 14px;
}
.detail-section {
  margin-bottom: 14px;
}
.section-label {
  color: #303133;
  font-weight: 600;
  font-size: 14px;
  margin-bottom: 6px;
}
.section-text {
  color: #606266;
  font-size: 14px;
  line-height: 23px;
  white-space: pre-line;
  word-break: break-word;
}
.section-text.muted,
.muted {
  color: #909399;
}
.reply-box {
  padding: 10px 12px;
  background: #f4f9ff;
  border-left: 3px solid #409eff;
  border-radius: 4px;
}
.event-timeline {
  padding-left: 4px;
  margin-top: 8px;
}
.event-title {
  color: #303133;
  font-weight: 500;
  font-size: 14px;
}
.event-role {
  margin-left: 8px;
  color: #909399;
  font-size: 12px;
  font-weight: 400;
}
.event-note {
  color: #606266;
  font-size: 13px;
  line-height: 21px;
  white-space: pre-line;
  margin-top: 3px;
}
.action-panel {
  margin-top: 16px;
  padding: 14px;
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  background: #fafcff;
}
.action-row {
  display: flex;
  justify-content: flex-end;
  margin-top: 10px;
}
.resolved-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding-bottom: 12px;
  margin-bottom: 12px;
  border-bottom: 1px solid #e4e7ed;
}
.wait-hint {
  margin-top: 14px;
  padding: 10px 12px;
  background: #f4f4f5;
  border-radius: 6px;
  color: #909399;
  font-size: 13px;
}
@media (max-width: 768px) {
  .head-actions {
    width: 100%;
  }
  .detail-head {
    flex-direction: column;
  }
}
</style>
