<template>
  <div class="page-card">
    <el-card shadow="never">
      <div class="stats-row">
        <button
          type="button"
          class="stat-item"
          :class="{ active: query.status === null }"
          @click="filterByStatus(null)"
        >
          <span class="stat-label">全部申报</span>
          <strong class="stat-value">{{ stats.total }}</strong>
        </button>
        <button
          type="button"
          class="stat-item stat-pending"
          :class="{ active: query.status === 0 }"
          @click="filterByStatus(0)"
        >
          <span class="stat-label">待审核</span>
          <strong class="stat-value">{{ stats.pending }}</strong>
        </button>
        <button
          type="button"
          class="stat-item stat-approved"
          :class="{ active: query.status === 1 }"
          @click="filterByStatus(1)"
        >
          <span class="stat-label">已通过</span>
          <strong class="stat-value">{{ stats.approved }}</strong>
        </button>
        <button
          type="button"
          class="stat-item stat-rejected"
          :class="{ active: query.status === 2 }"
          @click="filterByStatus(2)"
        >
          <span class="stat-label">已驳回</span>
          <strong class="stat-value">{{ stats.rejected }}</strong>
        </button>
        <button
          type="button"
          class="stat-item stat-withdrawn"
          :class="{ active: query.status === 3 }"
          @click="filterByStatus(3)"
        >
          <span class="stat-label">已撤回</span>
          <strong class="stat-value">{{ stats.withdrawn }}</strong>
        </button>
      </div>

      <div v-loading="overviewLoading" class="overview-section">
        <div class="section-head">
          <div class="section-title-wrap">
            <span class="section-title">我的授课课程</span>
            <span class="section-count">{{ courseOverview.length }} 门</span>
            <span v-if="pendingCourseCount" class="todo-count">待处理 {{ pendingCourseCount }} 门</span>
          </div>
          <el-button type="primary" link @click="fetchOverview">刷新</el-button>
        </div>

        <div v-if="courseOverview.length" class="course-grid">
          <article v-for="course in courseOverview" :key="course.courseId" class="course-card">
            <div class="course-top">
              <el-tag size="small" effect="plain">{{ course.semester }}</el-tag>
              <el-tag
                v-if="course.selectionId"
                size="small"
                :type="statusTagType(course.selectionStatus)"
              >
                {{ course.selectionStatusName }}
              </el-tag>
              <el-tag v-else size="small" type="info">未申报</el-tag>
            </div>

            <div class="course-name">{{ course.courseName }}</div>
            <div class="course-code">{{ course.courseCode }} · {{ course.college || '未填写学院' }}</div>

            <div class="course-facts">
              <div>
                <span>授课班级</span>
                <strong>{{ course.className || '未绑定班级' }}</strong>
              </div>
              <div>
                <span>班级人数</span>
                <strong>{{ course.classStudentCount || 0 }} 人</strong>
              </div>
              <div>
                <span>课程学分</span>
                <strong>{{ course.credit ?? '-' }}</strong>
              </div>
            </div>

            <div v-if="course.selectionId" class="course-book">
              <span>选用教材</span>
              <strong>{{ course.textbookTitle || '-' }}</strong>
              <div class="course-plan">
                <span>{{ course.bookRoleName || '未设置' }}</span>
                <span>{{ course.acceptOldEditionName || '未设置' }}</span>
                <span>最晚用书 {{ course.latestUseDate || '-' }}</span>
              </div>
              <div v-if="course.selectionStatus === 2 && course.latestReviewComment" class="course-reject">
                驳回意见：{{ course.latestReviewComment }}
              </div>
              <small>提交于 {{ formatTime(course.submitTime) }}</small>
            </div>
            <div v-else class="course-empty">尚未提交教材选用申报</div>

            <div class="course-actions">
              <el-button
                v-if="!course.selectionId || [2, 3].includes(course.selectionStatus)"
                type="primary"
                size="small"
                @click="handleCourseAction(course)"
              >
                {{ course.selectionId ? '重新申报' : '立即申报' }}
              </el-button>
              <el-button
                v-else-if="course.selectionStatus === 0"
                type="warning"
                plain
                size="small"
                @click="openOverviewSelection(course)"
              >
                编辑申报
              </el-button>
              <el-button
                v-else
                type="success"
                plain
                size="small"
                @click="openOverviewSelection(course)"
              >
                查看申报
              </el-button>
            </div>
          </article>
        </div>
        <el-empty v-else description="暂无授课课程" :image-size="58" />
      </div>

      <div class="records-head">
        <div class="section-title-wrap">
          <span class="section-title">我的申报记录</span>
          <span class="section-count">{{ total }} 条</span>
        </div>
      </div>

      <el-form :inline="true" :model="query" class="query-form" @submit.prevent>
        <el-form-item label="状态">
          <el-select v-model="query.status" clearable placeholder="全部" style="width: 130px" @change="handleSearch">
            <el-option v-for="s in STATUS_OPTIONS" :key="s.value" :label="s.label" :value="s.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="学期">
          <el-select
            v-model="query.semester"
            clearable
            filterable
            placeholder="全部学期"
            style="width: 170px"
            @change="handleSearch"
          >
            <el-option v-for="semester in semesterOptions" :key="semester" :label="semester" :value="semester" />
          </el-select>
        </el-form-item>
        <el-form-item label="关键字">
          <el-input
            v-model="query.keyword"
            clearable
            placeholder="课程 / 教材 / 班级"
            style="width: 220px"
            @keyup.enter="handleSearch"
            @clear="handleSearch"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="handleSearch">查询</el-button>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>

      <div class="toolbar">
        <el-button type="primary" :disabled="optionsLoading" @click="openCreate">新增申报</el-button>
      </div>

      <el-table v-loading="loading" :data="list" border stripe>
        <el-table-column label="课程" width="120">
          <template #default="{ row }">
            <div class="cell-main">{{ row.courseName }}</div>
            <div class="cell-sub">{{ row.courseCode }}</div>
          </template>
        </el-table-column>
        <el-table-column label="选用教材" width="175">
          <template #default="{ row }">
            <div class="cell-main">{{ row.textbookTitle }}</div>
            <div class="cell-sub">{{ row.publisher }} · ISBN {{ row.isbn }}</div>
            <div class="cell-sub">{{ row.bookRoleName || '-' }} · {{ row.acceptOldEditionName || '-' }}</div>
            <div v-if="row.latestUseDate" class="cell-sub">最晚用书：{{ row.latestUseDate }}</div>
          </template>
        </el-table-column>
        <el-table-column label="授课班级" width="118">
          <template #default="{ row }">
            <div>{{ row.className }}</div>
            <div class="cell-sub">{{ row.classNo }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="semester" label="学期" width="120" />
        <el-table-column prop="studentCount" label="人数" width="63" align="center" />
        <el-table-column label="状态" width="88" align="center">
          <template #default="{ row }">
            <el-tag :type="statusTagType(row.status)">{{ row.statusName }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="申报时间" width="130">
          <template #default="{ row }">{{ formatTime(row.submitTime) }}</template>
        </el-table-column>
        <el-table-column label="审核意见" width="115" show-overflow-tooltip>
          <template #default="{ row }">{{ reviewSummary(row) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="160" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link @click="openDetail(row)">详情</el-button>
            <el-button v-if="canEdit(row)" type="primary" link @click="openEdit(row)">
              {{ row.status === 0 ? '编辑' : '重新申报' }}
            </el-button>
            <el-button v-if="row.status === 0" type="warning" link @click="handleWithdraw(row)">撤回</el-button>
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

    <el-dialog
      v-model="formVisible"
      :title="dialogTitle"
      width="660px"
      destroy-on-close
      @closed="formRef?.clearValidate()"
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="108px">
        <el-form-item label="申报课程" prop="courseId">
          <el-select v-model="form.courseId" filterable placeholder="请选择本人授课课程" style="width: 100%" @change="handleCourseChange">
            <el-option
              v-for="c in courses"
              :key="c.id"
              class="multi-line-option"
              :label="`${c.courseName}（${c.courseCode}）`"
              :value="c.id"
            >
              <div class="option-title">{{ c.courseName }}</div>
              <div class="option-sub">{{ c.courseCode }} · {{ c.semester }}</div>
            </el-option>
          </el-select>
        </el-form-item>
        <el-form-item label="选用教材" prop="textbookId">
          <el-select v-model="form.textbookId" filterable placeholder="请选择教材" style="width: 100%">
            <el-option
              v-for="b in textbooks"
              :key="b.id"
              class="multi-line-option"
              :label="`${b.title}（${b.isbn}）`"
              :value="b.id"
            >
              <div class="option-title">{{ b.title }}</div>
              <div class="option-sub">{{ b.publisher }} · ISBN {{ b.isbn }} · ¥{{ Number(b.price).toFixed(2) }}</div>
            </el-option>
          </el-select>
        </el-form-item>
        <el-form-item label="用书班级" prop="classId">
          <el-select v-model="form.classId" filterable placeholder="请选择班级" style="width: 100%">
            <el-option
              v-for="c in classes"
              :key="c.id"
              class="multi-line-option"
              :label="`${c.className}（${c.classNo}）`"
              :value="c.id"
            >
              <div class="option-title">{{ c.className }}</div>
              <div class="option-sub">{{ c.college }} · {{ c.major }} · {{ c.studentCount }} 人</div>
            </el-option>
          </el-select>
        </el-form-item>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="学期" prop="semester">
              <el-input v-model="form.semester" disabled placeholder="选择课程后自动带出" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="预计人数" prop="studentCount">
              <el-input-number v-model="form.studentCount" :min="1" :max="1000" :step="1" step-strictly style="width: 100%" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="教材性质" prop="bookRole">
              <el-radio-group v-model="form.bookRole">
                <el-radio :value="1">必备</el-radio>
                <el-radio :value="2">参考</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="是否接受旧版" prop="acceptOldEdition">
              <el-radio-group v-model="form.acceptOldEdition">
                <el-radio :value="1">接受</el-radio>
                <el-radio :value="0">不接受</el-radio>
              </el-radio-group>
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="最晚用书日" prop="latestUseDate">
          <el-date-picker
            v-model="form.latestUseDate"
            type="date"
            value-format="YYYY-MM-DD"
            placeholder="请选择最晚用书日期"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="选用理由" prop="reason">
          <el-input
            v-model="form.reason"
            type="textarea"
            :rows="4"
            maxlength="500"
            show-word-limit
            placeholder="如：符合本专业人才培养方案，内容与课程目标匹配"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitForm">
          {{ form.id ? '保存并重新提交' : '立即提交' }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="detailVisible" title="申报详情" width="760px">
      <div v-if="detail" class="progress-wrap">
        <el-steps
          :active="detailProgress(detail).active"
          finish-status="success"
          :process-status="detailProgress(detail).process"
          align-center
        >
          <el-step title="提交申报" :description="formatTime(detail.submitTime)" />
          <el-step title="教务审核" description="审核课程与教材信息" />
          <el-step title="审核结果" :description="resultDescription(detail)" />
        </el-steps>
      </div>
      <el-descriptions v-if="detail" :column="2" border>
        <el-descriptions-item label="课程">{{ detail.courseName }}（{{ detail.courseCode }}）</el-descriptions-item>
        <el-descriptions-item label="申报状态">
          <el-tag :type="statusTagType(detail.status)">{{ detail.statusName }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="教材">{{ detail.textbookTitle }}</el-descriptions-item>
        <el-descriptions-item label="书号">{{ detail.isbn }}</el-descriptions-item>
        <el-descriptions-item label="出版社">{{ detail.publisher }}</el-descriptions-item>
        <el-descriptions-item label="版次">{{ detail.edition || '-' }}</el-descriptions-item>
        <el-descriptions-item label="作者">{{ detail.textbookAuthor || '-' }}</el-descriptions-item>
        <el-descriptions-item label="单价">¥{{ formatMoney(detail.price) }}</el-descriptions-item>
        <el-descriptions-item label="班级">{{ detail.className }}（{{ detail.classNo }}）</el-descriptions-item>
        <el-descriptions-item label="学期">{{ detail.semester }}</el-descriptions-item>
        <el-descriptions-item label="预计人数">{{ detail.studentCount }} 人</el-descriptions-item>
        <el-descriptions-item label="最晚用书日">{{ detail.latestUseDate || '-' }}</el-descriptions-item>
        <el-descriptions-item label="教材性质">{{ detail.bookRoleName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="旧版要求">{{ detail.acceptOldEditionName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="申报时间" :span="2">{{ formatTime(detail.submitTime) }}</el-descriptions-item>
        <el-descriptions-item label="审核意见" :span="2">{{ detail.latestReviewComment || '-' }}</el-descriptions-item>
        <el-descriptions-item label="选用理由" :span="2">{{ detail.reason || '-' }}</el-descriptions-item>
      </el-descriptions>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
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
const courses = ref([])
const textbooks = ref([])
const classes = ref([])
const optionsLoading = ref(true)
const overviewLoading = ref(false)
const courseOverview = ref([])
const query = reactive({ status: null, semester: '', keyword: '', page: 1, size: 10 })

const formVisible = ref(false)
const submitting = ref(false)
const formRef = ref()
const form = reactive({
  id: null,
  status: null,
  courseId: null,
  textbookId: null,
  classId: null,
  semester: '',
  studentCount: 1,
  bookRole: 1,
  acceptOldEdition: 1,
  latestUseDate: '',
  reason: ''
})

const detailVisible = ref(false)
const detail = ref(null)

const rules = {
  courseId: [{ required: true, message: '请选择申报课程', trigger: 'change' }],
  textbookId: [{ required: true, message: '请选择教材', trigger: 'change' }],
  classId: [{ required: true, message: '请选择用书班级', trigger: 'change' }],
  semester: [{ required: true, message: '请先选择课程', trigger: 'change' }],
  studentCount: [{ required: true, message: '请输入预计人数', trigger: 'change' }],
  bookRole: [{ required: true, message: '请选择教材性质', trigger: 'change' }],
  acceptOldEdition: [{ required: true, message: '请选择是否接受旧版', trigger: 'change' }],
  latestUseDate: [{ required: true, message: '请选择最晚用书日期', trigger: 'change' }]
}

const dialogTitle = computed(() => {
  if (!form.id) return '新增教材选用申报'
  return form.status === 0 ? '编辑待审核申报' : '修改并重新申报'
})

const semesterOptions = computed(() => {
  return [...new Set(courses.value.map((course) => course.semester).filter(Boolean))]
})

const pendingCourseCount = computed(() => {
  return courseOverview.value.filter((course) => {
    return !course.selectionId || [2, 3].includes(course.selectionStatus)
  }).length
})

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
  return row.status === 0 && row.latestReviewId ? '已重新提交，等待审核' : '-'
}

function canEdit(row) {
  return [0, 2, 3].includes(row.status)
}

async function fetchList() {
  loading.value = true
  try {
    const data = await request.get('/teacher/selections', {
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

async function fetchStats() {
  try {
    const data = await request.get('/teacher/selections/stats')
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

async function fetchOverview() {
  overviewLoading.value = true
  try {
    courseOverview.value = (await request.get('/teacher/selections/overview/courses')) || []
  } catch {
    courseOverview.value = []
  } finally {
    overviewLoading.value = false
  }
}

async function fetchOptions() {
  try {
    const [courseData, bookData, classData] = await Promise.all([
      request.get('/teacher/selections/options/courses'),
      request.get('/teacher/selections/options/textbooks'),
      request.get('/admin/classes/options')
    ])
    courses.value = courseData || []
    textbooks.value = bookData || []
    classes.value = classData || []
  } catch {
    courses.value = []
    textbooks.value = []
    classes.value = []
  } finally {
    optionsLoading.value = false
  }
}

function handleSearch() {
  query.page = 1
  fetchList()
}

function filterByStatus(status) {
  query.status = status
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

function resetForm() {
  Object.assign(form, {
    id: null,
    status: null,
    courseId: null,
    textbookId: null,
    classId: null,
    semester: '',
    studentCount: 1,
    bookRole: 1,
    acceptOldEdition: 1,
    latestUseDate: '',
    reason: ''
  })
  formRef.value?.clearValidate()
}

async function ensureOptionsReady() {
  if (!courses.value.length) {
    ElMessage.warning('当前账号没有可申报的授课课程')
    return false
  }
  if (!textbooks.value.length) {
    ElMessage.warning('当前没有可选用的教材')
    return false
  }
  if (!classes.value.length) {
    ElMessage.warning('当前没有可选用的班级')
    return false
  }
  return true
}

async function openCreate() {
  if (!(await ensureOptionsReady())) return
  resetForm()
  formVisible.value = true
}

async function openCreateForCourse(course) {
  if (!(await ensureOptionsReady())) return
  resetForm()
  form.courseId = course.courseId
  handleCourseChange(course.courseId)
  formVisible.value = true
}

function handleCourseAction(course) {
  if (course.selectionId) {
    openOverviewSelection(course)
  } else {
    openCreateForCourse(course)
  }
}

async function openOverviewSelection(course) {
  if (!course.selectionId) return
  try {
    const row = await request.get(`/teacher/selections/${course.selectionId}`)
    if (row.status === 1) {
      detail.value = row
      detailVisible.value = true
    } else {
      openEdit(row)
    }
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

function openEdit(row) {
  resetForm()
  Object.assign(form, {
    id: row.id,
    status: row.status,
    courseId: row.courseId,
    textbookId: row.textbookId,
    classId: row.classId,
    semester: row.semester,
    studentCount: row.studentCount,
    bookRole: row.bookRole ?? 1,
    acceptOldEdition: row.acceptOldEdition ?? 1,
    latestUseDate: row.latestUseDate || '',
    reason: row.reason || ''
  })
  formVisible.value = true
}

async function openDetail(row) {
  try {
    detail.value = await request.get(`/teacher/selections/${row.id}`)
    detailVisible.value = true
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

function handleCourseChange(courseId) {
  const course = courses.value.find((item) => item.id === courseId)
  form.semester = course?.semester || ''
  form.classId = course?.classId ?? null
  const selectedClass = classes.value.find((item) => item.id === form.classId)
  if (selectedClass) {
    form.studentCount = Math.max(selectedClass.studentCount || 1, 1)
  }
  formRef.value?.clearValidate(['semester', 'classId'])
}

function detailProgress(detail) {
  if (detail.status === 1) return { active: 3, process: 'success' }
  if (detail.status === 2) return { active: 2, process: 'error' }
  if (detail.status === 3) return { active: 1, process: 'wait' }
  return { active: 1, process: 'process' }
}

function resultDescription(detail) {
  if (detail.status === 1) return '已通过，可进入征订'
  if (detail.status === 2) return '已驳回，可修改后重新提交'
  if (detail.status === 3) return '已撤回，可重新申报'
  return '等待教务审核'
}

async function submitForm() {
  if (!formRef.value) return
  try {
    await formRef.value.validate()
  } catch {
    return
  }
  submitting.value = true
  const payload = {
    courseId: form.courseId,
    textbookId: form.textbookId,
    classId: form.classId,
    semester: form.semester,
    studentCount: form.studentCount,
    bookRole: form.bookRole,
    acceptOldEdition: form.acceptOldEdition,
    latestUseDate: form.latestUseDate,
    reason: form.reason.trim() || null
  }
  try {
    if (form.id) {
      await request.put(`/teacher/selections/${form.id}`, payload)
      ElMessage.success('已重新提交，等待教务审核')
    } else {
      await request.post('/teacher/selections', payload)
      ElMessage.success('申报提交成功')
    }
    formVisible.value = false
    query.page = 1
    fetchList()
    fetchStats()
    fetchOverview()
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    submitting.value = false
  }
}

async function handleWithdraw(row) {
  try {
    await ElMessageBox.confirm(`确定撤回「${row.courseName}」的教材选用申报吗？`, '撤回申报', {
      confirmButtonText: '撤回',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await request.put(`/teacher/selections/${row.id}/withdraw`)
    ElMessage.success('已撤回申报')
    fetchList()
    fetchStats()
    fetchOverview()
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

onMounted(async () => {
  await fetchOptions()
  await Promise.all([fetchList(), fetchStats(), fetchOverview()])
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
  padding: 4px 20px 8px;
  border: 0;
  border-left: 1px solid #ebeef5;
  border-bottom: 2px solid transparent;
  background: transparent;
  text-align: left;
  cursor: pointer;
  transition: border-color .2s ease, background-color .2s ease;
}
.stat-item:first-child {
  padding-left: 0;
  border-left: none;
}
.stat-item:hover {
  background: #f8fafc;
}
.stat-item.active {
  border-bottom-color: #409eff;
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
.overview-section {
  padding-bottom: 18px;
  margin-bottom: 18px;
  border-bottom: 1px solid #ebeef5;
}
.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}
.section-title-wrap {
  display: flex;
  align-items: baseline;
  gap: 8px;
}
.section-title {
  color: #303133;
  font-size: 15px;
  font-weight: 600;
}
.section-count {
  color: #909399;
  font-size: 12px;
}
.todo-count {
  padding: 2px 8px;
  border-radius: 10px;
  background: #fff7e6;
  color: #d48806;
  font-size: 11px;
  line-height: 18px;
}
.records-head {
  margin-bottom: 12px;
}
.course-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
}
.course-card {
  display: flex;
  flex-direction: column;
  min-width: 0;
  padding: 14px 16px;
  border: 1px solid #dfe7f1;
  border-radius: 8px;
  background: #fbfdff;
}
.course-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.course-name {
  margin-top: 11px;
  color: #1f2937;
  font-size: 16px;
  font-weight: 600;
  line-height: 24px;
}
.course-code {
  margin-top: 2px;
  color: #7a8699;
  font-size: 12px;
  line-height: 18px;
}
.course-facts {
  display: grid;
  grid-template-columns: 1.5fr 0.8fr 0.7fr;
  gap: 8px;
  padding: 10px 0;
  margin-top: 8px;
  border-top: 1px solid #eef2f7;
  border-bottom: 1px solid #eef2f7;
}
.course-facts div {
  min-width: 0;
}
.course-facts span,
.course-book span {
  display: block;
  color: #9aa5b5;
  font-size: 11px;
  line-height: 17px;
}
.course-facts strong {
  display: block;
  overflow: hidden;
  color: #465367;
  font-size: 12px;
  font-weight: 500;
  line-height: 19px;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.course-book {
  padding-top: 9px;
}
.course-book strong {
  display: block;
  overflow: hidden;
  color: #303133;
  font-size: 13px;
  font-weight: 500;
  line-height: 20px;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.course-book small {
  display: block;
  margin-top: 2px;
  color: #909399;
  font-size: 11px;
  line-height: 17px;
}
.course-plan {
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
  margin-top: 4px;
}
.course-plan span {
  display: inline-block;
  padding: 1px 6px;
  border-radius: 4px;
  background: #eef4fb;
  color: #58708c;
  font-size: 11px;
  line-height: 18px;
}
.course-reject {
  margin-top: 6px;
  padding: 5px 7px;
  border-radius: 4px;
  background: #fff1f0;
  color: #b8322a;
  font-size: 11px;
  line-height: 17px;
}
.course-empty {
  padding-top: 11px;
  color: #a0a8b5;
  font-size: 12px;
  line-height: 20px;
}
.course-actions {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}
.progress-wrap {
  padding: 4px 0 22px;
  margin-bottom: 16px;
  border-bottom: 1px solid #ebeef5;
}
.query-form {
  margin-bottom: 2px;
}
.toolbar {
  margin-bottom: 12px;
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
.option-title {
  line-height: 24px;
  color: #303133;
}
.option-sub {
  line-height: 18px;
  color: #909399;
  font-size: 12px;
}
:global(.el-select-dropdown__item.multi-line-option) {
  height: auto;
  min-height: 40px;
  line-height: 20px;
  padding-top: 5px;
  padding-bottom: 5px;
}
@media (max-width: 900px) {
  .query-form :deep(.el-form-item) {
    margin-right: 8px;
  }
  .course-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 640px) {
  .course-grid {
    grid-template-columns: 1fr;
  }
}
</style>
