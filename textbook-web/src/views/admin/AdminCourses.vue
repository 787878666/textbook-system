<template>
  <div class="courses-page">
    <el-card shadow="never" class="block">
      <template #header>
        <div class="head-row">
          <div>
            <div class="head-title">开课与名单</div>
            <div class="head-tip">维护学期开课信息，按班级生成名单快照并记录调整原因</div>
          </div>
          <div class="head-actions">
            <el-button plain @click="openImport">导入课程</el-button>
            <el-button :loading="loading" @click="fetchList">刷新</el-button>
            <el-button type="primary" @click="openCreate">新增开课</el-button>
          </div>
        </div>
      </template>

      <el-form :inline="true" :model="query" class="filter-form" @submit.prevent>
        <el-form-item label="学期">
          <el-select
            v-model="query.semester"
            clearable
            filterable
            allow-create
            default-first-option
            placeholder="全部学期"
            style="width: 190px"
            @change="handleSearch"
          >
            <el-option v-for="semester in semesterOptions" :key="semester" :label="semester" :value="semester" />
          </el-select>
        </el-form-item>
        <el-form-item label="关键字">
          <el-input
            v-model="query.keyword"
            clearable
            placeholder="课程代码 / 名称 / 教师 / 班级"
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

      <el-alert
        v-if="listError"
        class="state-alert"
        :type="hasData ? 'warning' : 'error'"
        :title="hasData ? '开课列表刷新失败，当前显示上次结果' : '开课列表加载失败'"
        :closable="false"
        show-icon
      >
        <div class="alert-body">
          <span>{{ listErrorMessage }}</span>
          <el-button size="small" type="primary" plain :loading="loading" @click="fetchList">重试</el-button>
        </div>
      </el-alert>

      <div class="table-wrap">
        <el-table v-loading="loading" :data="list" border stripe :empty-text="emptyText">
          <el-table-column label="课程" min-width="200">
            <template #default="{ row }">
              <div class="cell-main">{{ row.courseName }}</div>
              <div class="cell-sub">{{ row.courseCode }} · {{ row.college || '未填写学院' }} · {{ row.credit ?? '-' }} 学分</div>
            </template>
          </el-table-column>
          <el-table-column label="教师" width="130">
            <template #default="{ row }">{{ teacherName(row) }}</template>
          </el-table-column>
          <el-table-column label="班级" min-width="140">
            <template #default="{ row }">{{ className(row) }}</template>
          </el-table-column>
          <el-table-column prop="semester" label="学期" width="125" />
          <el-table-column label="计划人数 / 名单" width="170">
            <template #default="{ row }">
              <div>计划 {{ plannedText(row) }} 人<span v-if="rosterCountText(row) !== '-'"> · 名单 {{ rosterCountText(row) }} 人</span></div>
              <div class="cell-sub">快照：{{ rosterStatusText(row) }}</div>
            </template>
          </el-table-column>
          <el-table-column label="启用状态" width="112" align="center">
            <template #default="{ row }">
              <el-switch
                :model-value="isEnabled(row.status)"
                :loading="statusBusyId === row.id"
                active-text="启用"
                inactive-text="停用"
                inline-prompt
                @change="(val) => toggleStatus(row, val)"
              />
            </template>
          </el-table-column>
          <el-table-column label="操作" width="150" fixed="right">
            <template #default="{ row }">
              <el-button type="primary" link @click="openEdit(row)">编辑</el-button>
              <el-button type="primary" link @click="openRoster(row)">名单管理</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </el-card>

    <el-dialog v-model="formVisible" :title="formMode === 'create' ? '新增开课' : '编辑开课'" width="640px" :close-on-click-modal="false" destroy-on-close>
      <el-alert v-if="optionsError" class="state-alert" type="warning" :closable="false" show-icon title="教师/班级选项加载失败，请先重试">
        <div class="alert-body">
          <span>选项来自教务基础数据。</span>
          <el-button size="small" type="primary" plain :loading="optionsLoading" @click="loadOptions">重试加载选项</el-button>
        </div>
      </el-alert>
      <el-form label-width="92px" @submit.prevent>
        <div class="form-grid">
          <el-form-item label="课程代码" required>
            <el-input v-model="form.courseCode" maxlength="50" placeholder="如 CS101" />
          </el-form-item>
          <el-form-item label="课程名称" required>
            <el-input v-model="form.courseName" maxlength="100" placeholder="如 软件工程" />
          </el-form-item>
          <el-form-item label="所属学院" required>
            <el-input v-model="form.college" maxlength="100" placeholder="如 计算机学院" />
          </el-form-item>
          <el-form-item label="学分" required>
            <el-input-number v-model="form.credit" :min="0" :max="100" :precision="1" :step="0.5" controls-position="right" style="width: 100%" />
          </el-form-item>
          <el-form-item label="学期" required>
            <el-input v-model="form.semester" maxlength="30" placeholder="如 2026-2027-1" />
          </el-form-item>
          <el-form-item label="状态">
            <el-radio-group v-model="form.status">
              <el-radio :value="1">启用</el-radio>
              <el-radio :value="0">停用</el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="授课教师" required>
            <el-select v-model="form.teacherId" filterable :loading="optionsLoading" placeholder="请选择教师" style="width: 100%">
              <el-option v-for="teacher in options.teachers" :key="optionId(teacher)" :label="teacherLabel(teacher)" :value="optionId(teacher)" />
            </el-select>
          </el-form-item>
          <el-form-item label="授课班级" required>
            <el-select v-model="form.classId" filterable :loading="optionsLoading" placeholder="请选择班级" style="width: 100%">
              <el-option v-for="clazz in options.classes" :key="optionId(clazz)" :label="classLabel(clazz)" :value="optionId(clazz)" />
            </el-select>
          </el-form-item>
        </div>
      </el-form>
      <template #footer>
        <el-button :disabled="saving" @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitForm">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="importVisible" title="导入课程（先预览，不自动提交）" width="980px" :close-on-click-modal="false" destroy-on-close>
      <el-alert
        type="info"
        :closable="false"
        show-icon
        title="表头固定为：courseCode,courseName,teacherUsername,className,semester,credit"
        description="支持英文逗号、中文逗号或制表符；自动忽略空行。先点击“解析并预览”，只有全部行有效且无错误时才可确认导入。"
        class="state-alert"
      />
      <el-input
        v-model="importText"
        type="textarea"
        :rows="8"
        placeholder="粘贴 CSV 内容，例如：&#10;courseCode,courseName,teacherUsername,className,semester,credit&#10;CS101,软件工程,T001,软工1班,2026-2027-1,3"
        @input="invalidatePreview"
      />

      <el-alert
        v-if="localImport.errors?.length"
        class="state-alert import-top-alert"
        type="error"
        :title="localImport.errors.join('；')"
        :closable="false"
        show-icon
      />
      <el-alert
        v-if="importError"
        class="state-alert import-top-alert"
        type="error"
        title="导入预览失败"
        :closable="false"
        show-icon
      >
        <div class="alert-body">
          <span>{{ importErrorMessage }}</span>
          <el-button size="small" type="primary" plain :loading="importLoading" @click="runImportPreview">重试预览</el-button>
        </div>
      </el-alert>

      <div class="import-actions">
        <el-button type="primary" plain :loading="importLoading" :disabled="!importText.trim()" @click="runImportPreview">解析并预览</el-button>
        <span v-if="localImport.rows?.length" class="import-summary">
          本地解析 {{ localImport.rows.length }} 行：有效 {{ localImport.validCount }} 行，错误 {{ localImport.invalidCount }} 行
        </span>
      </div>

      <template v-if="importPreview">
        <div class="preview-summary">
          <el-tag type="info">共 {{ importPreview.total }} 行</el-tag>
          <el-tag type="success">有效 {{ importPreview.validCount }} 行</el-tag>
          <el-tag :type="importPreview.invalidCount ? 'danger' : 'success'">错误 {{ importPreview.invalidCount }} 行</el-tag>
        </div>
        <div class="preview-table-wrap">
          <el-table :data="importPreview.rows" border size="small" max-height="300">
            <el-table-column prop="rowIndex" label="行号" width="68" align="center" />
            <el-table-column prop="courseCode" label="课程代码" width="110" />
            <el-table-column prop="courseName" label="课程名称" min-width="130" />
            <el-table-column prop="teacherUsername" label="教师工号" width="105" />
            <el-table-column prop="className" label="班级" width="120" />
            <el-table-column prop="semester" label="学期" width="120" />
            <el-table-column prop="credit" label="学分" width="70" />
            <el-table-column label="校验结果" min-width="190">
              <template #default="{ row }">
                <el-tag v-if="row.valid" type="success" size="small">有效</el-tag>
                <span v-else class="row-error">{{ row.errors?.join('；') || '校验不通过' }}</span>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </template>

      <template #footer>
        <el-button :disabled="importConfirming" @click="importVisible = false">取消</el-button>
        <el-button
          type="primary"
          :loading="importConfirming"
          :disabled="!canConfirmImport || importLoading || !!importError"
          @click="confirmImport"
        >确认导入{{ importPreview ? `（${importPreview.validCount} 行）` : '' }}</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="rosterVisible" :title="`名单管理${rosterCourse ? ' · ' + rosterCourse.courseName : ''}`" size="min(920px, 96vw)" destroy-on-close>
      <div class="drawer-body">
        <div class="drawer-head">
          <div class="drawer-head-text">
            <div class="drawer-course">{{ rosterCourse?.courseName }}（{{ rosterCourse?.courseCode }}）</div>
            <div class="cell-sub">{{ rosterCourse?.semester }} · {{ teacherName(rosterCourse || {}) }} · {{ className(rosterCourse || {}) }}</div>
          </div>
          <el-button :loading="rosterLoading" @click="refreshRoster">刷新名单</el-button>
        </div>

        <el-alert v-if="rosterLoadError" class="state-alert" type="error" :title="'名单加载失败'" :closable="false" show-icon>
          <div class="alert-body">
            <span>{{ rosterLoadErrorMessage }}</span>
            <el-button size="small" type="primary" plain :loading="rosterLoading" @click="loadRoster()">重试</el-button>
          </div>
        </el-alert>

        <div v-loading="rosterLoading" class="roster-main">
          <template v-if="rosterInitialized">
            <div class="roster-toolbar">
              <span class="section-title">名单快照</span>
              <span class="section-tip">共 {{ rosterList.length }} 人</span>
            </div>
            <div class="table-wrap">
              <el-table :data="rosterList" border stripe size="small" empty-text="名单快照为空">
                <el-table-column label="学生" min-width="140">
                  <template #default="{ row }">
                    <div class="cell-main">{{ rosterStudentName(row) }}</div>
                    <div class="cell-sub">{{ rosterStudentUsername(row) }}</div>
                  </template>
                </el-table-column>
                <el-table-column label="班级" min-width="120">
                  <template #default="{ row }">{{ rosterStudentClass(row) }}</template>
                </el-table-column>
                <el-table-column label="名单状态" width="110">
                  <template #default="{ row }">{{ rosterRowStatus(row) }}</template>
                </el-table-column>
                <el-table-column label="来源" width="115">
                  <template #default="{ row }">{{ rosterRowSource(row) }}</template>
                </el-table-column>
                <el-table-column label="原因" min-width="150" show-overflow-tooltip>
                  <template #default="{ row }">{{ rosterRowReason(row) }}</template>
                </el-table-column>
              </el-table>
            </div>

            <el-card shadow="never" class="block action-card">
              <template #header><span class="section-title">名单调整</span></template>
              <el-form label-width="92px" @submit.prevent>
                <el-form-item label="学生" required>
                  <el-select
                    v-model="rosterForm.studentId"
                    filterable
                    clearable
                    :loading="studentsLoading"
                    placeholder="选择启用状态的学生"
                    style="width: 100%"
                    @focus="ensureStudents"
                  >
                    <el-option
                      v-for="student in students"
                      :key="student.id"
                      :label="studentLabel(student)"
                      :value="student.id"
                    />
                  </el-select>
                  <div v-if="studentsError" class="form-error">
                    {{ studentsErrorMessage }}
                    <el-button type="primary" link :loading="studentsLoading" @click="loadStudents(true)">重试</el-button>
                  </div>
                  <div v-else-if="!studentsLoading && !students.length" class="form-tip">暂无启用学生，可点击选择框重新加载。</div>
                </el-form-item>
                <el-form-item label="动作" required>
                  <el-select v-model="rosterForm.action" style="width: 100%">
                    <el-option v-for="item in ROSTER_ACTIONS" :key="item.value" :label="item.label" :value="item.value" />
                  </el-select>
                </el-form-item>
                <el-alert v-if="['TRANSFER', 'REMOVE'].includes(rosterForm.action)" type="warning" :closable="false"
                  title="移出原课程会撤销征订中的未付选择、自备和候补，释放旧书名额。已付订单仍可领书。" />
                <el-form-item v-if="rosterForm.action === 'TRANSFER'" label="目标课程" required>
                  <el-select
                    v-model="rosterForm.targetCourseId"
                    filterable
                    clearable
                    :loading="targetLoading"
                    placeholder="选择其他课程"
                    style="width: 100%"
                    @focus="ensureTargetCourses"
                  >
                    <el-option
                      v-for="course in targetCourses"
                      :key="course.id"
                      :label="`${course.courseName}（${course.courseCode} · ${course.semester} · ${className(course)}）`"
                      :value="course.id"
                    />
                  </el-select>
                  <div v-if="targetError" class="form-error">
                    {{ targetErrorMessage }}
                    <el-button type="primary" link :loading="targetLoading" @click="loadTargetCourses">重试</el-button>
                  </div>
                </el-form-item>
                <el-form-item label="原因" required>
                  <el-input
                    v-model="rosterForm.reason"
                    type="textarea"
                    :rows="3"
                    maxlength="500"
                    show-word-limit
                    placeholder="记录原因（必填）"
                  />
                </el-form-item>
              </el-form>
              <div class="drawer-action-row">
                <el-button type="primary" :loading="rosterSubmitting" :disabled="rosterSubmitting || rosterLoading" @click="submitRosterAction">提交名单调整</el-button>
              </div>
            </el-card>
          </template>
          <div v-else-if="!rosterLoading && !rosterLoadError" class="snapshot-empty">
            <el-empty description="尚未生成名单快照">
              <el-button type="primary" :loading="rosterInitializing" @click="initializeRoster">按班级启用学生生成快照</el-button>
            </el-empty>
            <div class="form-tip center">生成后可在此补录、设置选修例外、移除或转入其他课程。</div>
          </div>
        </div>

        <el-card shadow="never" class="block history-card">
          <template #header>
            <div class="roster-toolbar">
              <span class="section-title">名单调整历史</span>
              <el-button type="primary" link :loading="changesLoading" @click="loadChanges()">刷新历史</el-button>
            </div>
          </template>
          <el-alert v-if="changesError" class="state-alert" type="warning" :closable="false" show-icon title="调整历史加载失败">
            <div class="alert-body">
              <span>{{ changesErrorMessage }}</span>
              <el-button size="small" type="primary" plain :loading="changesLoading" @click="loadChanges()">重试</el-button>
            </div>
          </el-alert>
          <div class="table-wrap">
            <el-table v-loading="changesLoading" :data="rosterChanges" border stripe size="small" empty-text="暂无名单调整记录">
              <el-table-column label="时间" width="140">
                <template #default="{ row }">{{ formatDateTime(changeTime(row)) }}</template>
              </el-table-column>
              <el-table-column label="动作" width="100">
                <template #default="{ row }">{{ changeActionText(row) }}</template>
              </el-table-column>
              <el-table-column label="学生" min-width="130">
                <template #default="{ row }">
                  <div>{{ changeStudentName(row) }}</div>
                  <div class="cell-sub">{{ changeStudentUsername(row) }}</div>
                </template>
              </el-table-column>
              <el-table-column label="原因" min-width="170" show-overflow-tooltip>
                <template #default="{ row }">{{ row.reason || '-' }}</template>
              </el-table-column>
              <el-table-column label="操作人 / 目标课程" min-width="130">
                <template #default="{ row }">{{ changeExtra(row) }}</template>
              </el-table-column>
            </el-table>
          </div>
        </el-card>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/utils/request'
import { errorText } from '@/utils/loadErrors'
import {
  importRowsPayload,
  parseCourseImportCsv,
  extractList,
  formatDateTime
} from '@/utils/phase2'

const ROSTER_ACTIONS = [
  { value: 'ADD', label: '补录（ADD）' },
  { value: 'EXCEPTION', label: '选修例外（EXCEPTION）' },
  { value: 'REMOVE', label: '移除（REMOVE）' },
  { value: 'TRANSFER', label: '转入目标课程（TRANSFER）' }
]

const loading = ref(false)
const list = ref([])
const hasData = ref(false)
const listError = ref(null)
const listErrorMessage = computed(() => errorText(listError.value) || '加载开课列表失败，请稍后重试')
const query = reactive({ semester: '', keyword: '' })

const options = reactive({ teachers: [], classes: [], semesters: [] })
const optionsLoading = ref(false)
const optionsError = ref(null)
const semesterOptions = computed(() => {
  const values = options.semesters.map(semesterValue).filter(Boolean)
  for (const row of list.value) if (row?.semester) values.push(row.semester)
  return [...new Set(values)].sort()
})

const formVisible = ref(false)
const formMode = ref('create')
const saving = ref(false)
const form = reactive({
  id: null,
  courseCode: '',
  courseName: '',
  college: '',
  credit: null,
  semester: '',
  teacherId: null,
  classId: null,
  status: 1
})
const statusBusyId = ref(null)

const importVisible = ref(false)
const importText = ref('')
const importLoading = ref(false)
const importConfirming = ref(false)
const importPreview = ref(null)
const importError = ref(null)
const localImport = ref({ headerOk: false, rows: [], errors: [], validCount: 0, invalidCount: 0 })
const importErrorMessage = computed(() => errorText(importError.value) || '请稍后重试')

const canConfirmImport = computed(() => {
  const preview = importPreview.value
  if (!preview || importError.value) return false
  if (!(preview.total > 0) || preview.invalidCount !== 0) return false
  if (!Array.isArray(preview.rows) || preview.rows.length !== preview.total) return false
  return preview.rows.every(row => row.valid === true && !(row.errors?.length))
})

const rosterVisible = ref(false)
const rosterCourse = ref(null)
const rosterLoading = ref(false)
const rosterInitialized = ref(false)
const rosterList = ref([])
const rosterInfo = ref(null)
const rosterLoadError = ref(null)
const rosterInitializing = ref(false)
const rosterSubmitting = ref(false)
const rosterLoadErrorMessage = computed(() => errorText(rosterLoadError.value) || '请稍后重试')
const rosterForm = reactive({ studentId: null, action: 'ADD', reason: '', targetCourseId: null })

const students = ref([])
const studentsLoading = ref(false)
const studentsLoaded = ref(false)
const studentsError = ref(null)
const studentsErrorMessage = computed(() => errorText(studentsError.value) || '启用学生加载失败')

const targetCourses = ref([])
const targetLoading = ref(false)
const targetError = ref(null)
const targetErrorMessage = computed(() => errorText(targetError.value) || '课程列表加载失败')

const rosterChanges = ref([])
const changesLoading = ref(false)
const changesError = ref(null)
const changesErrorMessage = computed(() => errorText(changesError.value) || '请稍后重试')

const emptyText = computed(() => {
  if (listError.value && hasData.value) return '上次成功加载时暂无开课数据'
  if (listError.value) return '开课列表加载失败，请点击重试'
  return '暂无开课数据'
})

function optionId(option) {
  if (option == null) return null
  if (typeof option === 'object') return option.id ?? option.value ?? option.userId ?? option.classId ?? option.teacherId ?? null
  return option
}

function teacherLabel(teacher) {
  if (teacher == null) return '-'
  if (typeof teacher !== 'object') return String(teacher)
  const name = teacher.realName || teacher.name || teacher.teacherName || teacher.username || `教师 #${optionId(teacher)}`
  return teacher.username && teacher.username !== name ? `${name}（${teacher.username}）` : name
}

function classLabel(clazz) {
  if (clazz == null) return '-'
  if (typeof clazz !== 'object') return String(clazz)
  const name = clazz.className || clazz.name || `班级 #${optionId(clazz)}`
  return clazz.classNo ? `${name}（${clazz.classNo}）` : name
}

function semesterValue(semester) {
  if (semester == null) return ''
  if (typeof semester === 'object') return String(semester.semester || semester.value || semester.label || semester.name || '')
  return String(semester)
}

function studentLabel(student) {
  const name = student.realName || student.name || student.username || `学生 #${student.id}`
  const extra = [student.username, student.className].filter(Boolean).join(' · ')
  return extra ? `${name}（${extra}）` : name
}

function teacherName(row) {
  return row?.teacherName || row?.teacher?.realName || row?.teacher?.name || (row?.teacherUsername ? row.teacherUsername : '-')
}

function className(row) {
  return row?.className || row?.clazz?.className || row?.classInfo?.className || '-'
}

function plannedText(row) {
  const value = row?.plannedCount ?? row?.planCount ?? row?.expectedCount ?? row?.studentCount ?? row?.classStudentCount
  return value ?? '-'
}

function rosterCountText(row) {
  const value = row?.rosterActiveCount ?? row?.rosterCount ?? row?.snapshotCount ?? row?.rosterSize
  return value ?? '-'
}

function rosterStatusText(row) {
  const name = row?.rosterStatusName || row?.snapshotStatusName || row?.rosterSnapshotStatusName
  if (name) return name
  const raw = row?.rosterStatus ?? row?.snapshotStatus ?? row?.rosterSnapshotStatus
  if (raw != null && raw !== '') return raw
  const flag = row?.rosterSnapshotted ?? row?.rosterInitialized ?? row?.hasRoster ?? row?.snapshotInitialized
  if (flag !== undefined && flag !== null) return flag ? '已生成快照' : '未生成快照'
  if (row?.snapshotId != null) return '已生成快照'
  return '-'
}

function isEnabled(status) {
  return status === 1 || status === '1' || status === true || status === 'ENABLED' || status === 'ACTIVE'
}

function isUserEnabled(user) {
  return user?.status == null || isEnabled(user.status)
}

async function fetchList() {
  loading.value = true
  try {
    const data = await request.get('/admin/course-offerings', {
      params: {
        semester: query.semester?.trim() || undefined,
        keyword: query.keyword?.trim() || undefined
      }
    })
    list.value = extractList(data)
    hasData.value = true
    listError.value = null
  } catch (err) {
    listError.value = err || new Error('加载开课列表失败')
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  fetchList()
}

function handleReset() {
  query.semester = ''
  query.keyword = ''
  fetchList()
}

async function loadOptions() {
  optionsLoading.value = true
  try {
    const data = await request.get('/admin/course-offerings/options')
    options.teachers = Array.isArray(data?.teachers) ? data.teachers : []
    options.classes = Array.isArray(data?.classes) ? data.classes : []
    options.semesters = Array.isArray(data?.semesters) ? data.semesters : []
    optionsError.value = null
  } catch (err) {
    optionsError.value = err || new Error('加载选项失败')
  } finally {
    optionsLoading.value = false
  }
}

async function loadTargetCourses() {
  targetLoading.value = true
  try {
    const data = await request.get('/admin/course-offerings')
    const all = extractList(data)
    const currentId = rosterCourse.value?.id
    targetCourses.value = all.filter(course => course && String(course.id) !== String(currentId))
    targetError.value = null
  } catch (err) {
    targetError.value = err || new Error('加载目标课程失败')
  } finally {
    targetLoading.value = false
  }
}

function ensureTargetCourses() {
  if (!targetCourses.value.length && !targetLoading.value) loadTargetCourses()
}

async function loadStudents(force = false) {
  if (studentsLoading.value) return
  if (studentsLoaded.value && !force) return
  studentsLoading.value = true
  try {
    const collected = []
    let page = 1
    let total = Infinity
    while (page <= 20) {
      const data = await request.get('/admin/users', { params: { page, size: 100, role: 'STUDENT' } })
      const rows = extractList(data)
      collected.push(...rows)
      total = Number(data?.total)
      if (!Number.isFinite(total)) total = collected.length
      if (!rows.length || collected.length >= total) break
      page += 1
    }
    const seen = new Set()
    students.value = collected.filter((user) => {
      if (!user) return false
      const roleOk = !user.role || user.role === 'STUDENT'
      if (!roleOk || !isUserEnabled(user) || user.id == null) return false
      if (seen.has(user.id)) return false
      seen.add(user.id)
      return true
    })
    studentsLoaded.value = true
    studentsError.value = null
  } catch (err) {
    studentsError.value = err || new Error('加载学生失败')
  } finally {
    studentsLoading.value = false
  }
}

function ensureStudents() {
  if (!studentsLoaded.value && !studentsLoading.value) loadStudents()
}

function openCreate() {
  Object.assign(form, {
    id: null,
    courseCode: '',
    courseName: '',
    college: '',
    credit: null,
    semester: query.semester?.trim() || '',
    teacherId: null,
    classId: null,
    status: 1
  })
  formMode.value = 'create'
  formVisible.value = true
  if (optionsError.value) loadOptions()
}

function openEdit(row) {
  Object.assign(form, {
    id: row.id,
    courseCode: row.courseCode || '',
    courseName: row.courseName || '',
    college: row.college || '',
    credit: row.credit == null || row.credit === '' ? null : Number(row.credit),
    semester: row.semester || '',
    teacherId: row.teacherId ?? row.teacher?.id ?? null,
    classId: row.classId ?? row.clazz?.id ?? null,
    status: isEnabled(row.status) ? 1 : 0
  })
  formMode.value = 'edit'
  formVisible.value = true
  if (optionsError.value) loadOptions()
}

async function submitForm() {
  if (saving.value) return
  if (!form.courseCode.trim()) return ElMessage.warning('请填写课程代码')
  if (!form.courseName.trim()) return ElMessage.warning('请填写课程名称')
  if (!form.college.trim()) return ElMessage.warning('请填写所属学院')
  if (form.credit == null || !Number.isFinite(Number(form.credit)) || Number(form.credit) < 0) return ElMessage.warning('请填写有效学分')
  if (!form.semester.trim()) return ElMessage.warning('请填写学期')
  if (form.teacherId == null) return ElMessage.warning('请选择授课教师')
  if (form.classId == null) return ElMessage.warning('请选择授课班级')
  const payload = {
    courseCode: form.courseCode.trim(),
    courseName: form.courseName.trim(),
    college: form.college.trim(),
    credit: Number(form.credit),
    semester: form.semester.trim(),
    teacherId: form.teacherId,
    classId: form.classId,
    status: Number(form.status)
  }
  saving.value = true
  try {
    if (formMode.value === 'create') {
      await request.post('/admin/course-offerings', payload)
      ElMessage.success('开课信息已新增')
    } else {
      await request.put(`/admin/course-offerings/${form.id}`, payload)
      ElMessage.success('开课信息已更新')
    }
    formVisible.value = false
    await Promise.all([fetchList(), loadOptions()])
  } catch {
    // 请求拦截器已提示错误
  } finally {
    saving.value = false
  }
}

async function toggleStatus(row, enabled) {
  if (!row || statusBusyId.value != null) return
  const target = enabled ? 1 : 0
  try {
    await ElMessageBox.confirm(
      `确定${target === 1 ? '启用' : '停用'}「${row.courseName}」吗？`,
      target === 1 ? '启用开课' : '停用开课',
      { confirmButtonText: target === 1 ? '启用' : '停用', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  statusBusyId.value = row.id
  try {
    await request.put(`/admin/course-offerings/${row.id}/status`, { status: target })
    ElMessage.success(target === 1 ? '已启用' : '已停用')
    await fetchList()
  } catch {
    // 请求拦截器已提示错误
  } finally {
    statusBusyId.value = null
  }
}

// ---------- CSV 导入 ----------
function openImport() {
  importText.value = ''
  importPreview.value = null
  importError.value = null
  localImport.value = { headerOk: false, rows: [], errors: [], validCount: 0, invalidCount: 0 }
  importVisible.value = true
}

function invalidatePreview() {
  importPreview.value = null
  importError.value = null
  localImport.value = { headerOk: false, rows: [], errors: [], validCount: 0, invalidCount: 0 }
}

async function runImportPreview() {
  if (importLoading.value) return
  importError.value = null
  const local = parseCourseImportCsv(importText.value)
  localImport.value = local
  if (!local.headerOk || !local.rows.length) {
    importPreview.value = null
    return
  }
  importLoading.value = true
  try {
    const data = await request.post('/admin/course-offerings/import/preview', {
      rows: importRowsPayload(local.rows)
    })
    const serverRows = Array.isArray(data?.rows) ? data.rows : []
    const mergedRows = (serverRows.length ? serverRows : local.rows).map((serverRow, index) => {
      const localRow = local.rows.find(item => item.rowIndex === serverRow?.rowIndex) || local.rows[index] || {}
      const serverErrors = Array.isArray(serverRow?.errors) ? serverRow.errors : []
      const errors = [...new Set([...serverErrors, ...(localRow.errors || [])])]
      const valid = serverRow?.valid !== undefined ? Boolean(serverRow.valid) : Boolean(localRow.valid)
      return {
        ...localRow,
        ...serverRow,
        rowIndex: serverRow?.rowIndex ?? localRow.rowIndex,
        errors,
        valid: valid && errors.length === 0
      }
    })
    const total = Number.isFinite(Number(data?.total)) ? Number(data.total) : mergedRows.length
    const validCount = mergedRows.filter(row => row.valid).length
    importPreview.value = {
      total,
      validCount,
      invalidCount: Math.max(total - validCount, 0),
      rows: mergedRows
    }
  } catch (err) {
    importPreview.value = null
    importError.value = err || new Error('预览失败')
  } finally {
    importLoading.value = false
  }
}

async function confirmImport() {
  if (!canConfirmImport.value || importConfirming.value) return
  const rows = importPreview.value.rows.filter(row => row.valid)
  importConfirming.value = true
  try {
    await request.post('/admin/course-offerings/import/confirm', { rows: importRowsPayload(rows) })
    ElMessage.success(`已确认导入 ${rows.length} 门课程`)
    importVisible.value = false
    await Promise.all([fetchList(), loadOptions()])
  } catch {
    // 请求拦截器已提示错误，不自动重复提交
  } finally {
    importConfirming.value = false
  }
}

// ---------- 名单管理 ----------
function firstDefined(...values) {
  return values.find(value => value !== undefined && value !== null)
}

function splitRosterResponse(data) {
  let rows = []
  if (Array.isArray(data)) {
    rows = data
  } else if (data && typeof data === 'object') {
    for (const key of ['students', 'roster', 'items', 'list', 'records', 'entries']) {
      if (Array.isArray(data[key])) {
        rows = data[key]
        break
      }
    }
  }
  return rows
}

async function openRoster(row) {
  rosterCourse.value = row
  rosterInfo.value = null
  rosterList.value = []
  rosterInitialized.value = false
  rosterLoadError.value = null
  rosterChanges.value = []
  changesError.value = null
  rosterForm.studentId = null
  rosterForm.action = 'ADD'
  rosterForm.reason = ''
  rosterForm.targetCourseId = null
  rosterVisible.value = true
  loadStudents()
  loadTargetCourses()
  await Promise.all([loadRoster(row.id), loadChanges(row.id)])
}

async function loadRoster(courseId = rosterCourse.value?.id) {
  if (courseId == null) return
  rosterLoading.value = true
  try {
    const data = await request.get(`/admin/course-offerings/${courseId}/roster`)
    rosterInfo.value = data && typeof data === 'object' ? data : {}
    const rows = splitRosterResponse(data)
    rosterList.value = rows
    const flag = firstDefined(
      data?.snapshotted,
      data?.initialized,
      data?.hasSnapshot,
      data?.snapshotInitialized,
      data?.rosterInitialized,
      data?.hasRoster
    )
    if (flag !== undefined) {
      rosterInitialized.value = Boolean(flag)
    } else if (Array.isArray(data)) {
      rosterInitialized.value = true
    } else {
      rosterInitialized.value = Boolean(
        data?.snapshotId != null
        || data?.snapshot?.id != null
        || rows.length > 0
      )
    }
    rosterLoadError.value = null
  } catch (err) {
    rosterLoadError.value = err || new Error('加载名单失败')
  } finally {
    rosterLoading.value = false
  }
}

async function initializeRoster() {
  if (rosterInitializing.value || rosterCourse.value?.id == null) return
  try {
    await ElMessageBox.confirm('将按班级启用学生生成名单快照，是否继续？', '生成名单快照', {
      confirmButtonText: '生成快照', cancelButtonText: '取消', type: 'warning'
    })
  } catch {
    return
  }
  rosterInitializing.value = true
  try {
    await request.post(`/admin/course-offerings/${rosterCourse.value.id}/roster/initialize`)
    ElMessage.success('名单快照已生成')
    await Promise.all([loadRoster(), loadChanges(), fetchList()])
  } catch {
    // 请求拦截器已提示错误
  } finally {
    rosterInitializing.value = false
  }
}

async function refreshRoster() {
  await Promise.all([loadRoster(), loadChanges()])
}

async function submitRosterAction() {
  if (rosterSubmitting.value || rosterCourse.value?.id == null) return
  if (rosterForm.studentId == null) return ElMessage.warning('请选择学生')
  if (!rosterForm.action) return ElMessage.warning('请选择名单动作')
  const reason = rosterForm.reason.trim()
  if (!reason) return ElMessage.warning('请记录原因')
  if (rosterForm.action === 'TRANSFER') {
    if (rosterForm.targetCourseId == null) return ElMessage.warning('请选择目标课程')
    if (String(rosterForm.targetCourseId) === String(rosterCourse.value.id)) return ElMessage.warning('目标课程不能是当前课程')
  }
  const payload = {
    action: rosterForm.action,
    studentId: rosterForm.studentId,
    reason
  }
  if (rosterForm.action === 'TRANSFER') payload.targetCourseId = rosterForm.targetCourseId
  rosterSubmitting.value = true
  try {
    await request.post(`/admin/course-offerings/${rosterCourse.value.id}/roster/actions`, payload)
    ElMessage.success('名单调整已保存')
    rosterForm.studentId = null
    rosterForm.action = 'ADD'
    rosterForm.reason = ''
    rosterForm.targetCourseId = null
    await Promise.all([loadRoster(), loadChanges(), fetchList()])
  } catch {
    // 请求拦截器已提示错误，保留填写内容
  } finally {
    rosterSubmitting.value = false
  }
}

async function loadChanges(courseId = rosterCourse.value?.id) {
  if (courseId == null) return
  changesLoading.value = true
  try {
    const data = await request.get(`/admin/course-offerings/${courseId}/roster/changes`)
    rosterChanges.value = extractList(data)
    changesError.value = null
  } catch (err) {
    changesError.value = err || new Error('加载调整历史失败')
  } finally {
    changesLoading.value = false
  }
}

function rosterStudentName(row) {
  return row?.studentName || row?.realName || row?.name || row?.student?.realName || `学生 #${row?.studentId ?? '-'}`
}

function rosterStudentUsername(row) {
  return row?.studentUsername || row?.username || row?.studentNo || row?.student?.username || '-'
}

function rosterStudentClass(row) {
  return row?.className || row?.classSnapshotName || row?.student?.className || '-'
}

function rosterRowStatus(row) {
  const name = row?.statusName || row?.rosterStatusName
  if (name) return name
  const raw = row?.status ?? row?.state
  if (raw === 1 || raw === '1' || raw === 'ACTIVE') return '在名单'
  if (raw === 0 || raw === '0' || ['REMOVED', 'INACTIVE', 'TRANSFERRED'].includes(String(raw).toUpperCase())) return '已移出'
  return raw ?? '-'
}

function rosterRowSource(row) {
  const name = row?.sourceName || row?.sourceLabel
  if (name) return name
  const raw = row?.source ?? row?.sourceType
  const labels = { ENROLLED: '班级名单', ADD: '补录', EXCEPTION: '选修例外', TRANSFER: '转入', CLASS: '班级名单' }
  return labels[String(raw || '').toUpperCase()] || raw || '-'
}

function rosterRowReason(row) {
  return row?.reason || row?.note || row?.remark || '-'
}

function changeTime(row) {
  return row?.createdAt || row?.changeTime || row?.time || row?.operatedAt || row?.updatedAt
}

function changeActionText(row) {
  const key = row?.action || row?.changeType
  const labels = { INITIALIZE: '初始化快照', ADD: '补录', EXCEPTION: '选修例外', REMOVE: '移除', TRANSFER: '转入目标课程' }
  return row?.actionName || ROSTER_ACTIONS.find(item => item.value === key)?.label || labels[key] || key || '-'
}

function changeStudentName(row) {
  return row?.studentName || row?.realName || row?.student?.realName || `学生 #${row?.studentId ?? '-'}`
}

function changeStudentUsername(row) {
  return row?.studentUsername || row?.username || row?.student?.username || '-'
}

function changeExtra(row) {
  const parts = []
  const operator = row?.actorName || row?.operatorName || row?.createdByName || row?.operator?.realName || row?.operatorUsername
  if (operator) parts.push(`操作人：${operator}`)
  const target = row?.targetCourseName || row?.targetCourse?.courseName
  if (target) parts.push(`目标：${target}`)
  else if (row?.targetCourseId != null) parts.push(`目标课程 #${row.targetCourseId}`)
  return parts.length ? parts.join('；') : '-'
}

onMounted(() => {
  fetchList()
  loadOptions()
})
</script>

<style scoped>
.courses-page {
  max-width: 1280px;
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
  flex-wrap: wrap;
}
.head-actions .el-button + .el-button {
  margin-left: 0;
}
.filter-form {
  margin-bottom: 4px;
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
.table-wrap,
.preview-table-wrap,
.drawer-body {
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
.form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 14px;
}
.form-tip {
  color: #909399;
  font-size: 12px;
  line-height: 18px;
  margin-top: 4px;
}
.form-tip.center {
  text-align: center;
}
.form-error {
  color: #f56c6c;
  font-size: 12px;
  line-height: 20px;
  margin-top: 4px;
}
.import-top-alert {
  margin-top: 12px;
}
.import-actions {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 12px 0;
  flex-wrap: wrap;
}
.import-summary {
  color: #606266;
  font-size: 13px;
}
.preview-summary {
  display: flex;
  gap: 8px;
  margin-bottom: 10px;
  flex-wrap: wrap;
}
.row-error {
  color: #f56c6c;
  font-size: 12px;
  line-height: 18px;
}
.drawer-body {
  padding: 0 2px 16px;
  overflow: visible;
}
.drawer-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}
.drawer-head-text {
  min-width: 0;
}
.drawer-course {
  color: #303133;
  font-size: 16px;
  font-weight: 600;
  line-height: 24px;
}
.roster-main {
  min-height: 120px;
  margin-bottom: 16px;
}
.roster-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}
.section-title {
  color: #303133;
  font-size: 15px;
  font-weight: 600;
}
.section-tip {
  color: #909399;
  font-size: 12px;
}
.snapshot-empty {
  padding: 16px 0 6px;
}
.action-card {
  margin-top: 16px;
}
.drawer-action-row {
  display: flex;
  justify-content: flex-end;
}
.history-card {
  margin-bottom: 0;
}
@media (max-width: 768px) {
  .form-grid {
    grid-template-columns: 1fr;
  }
  .head-actions {
    width: 100%;
  }
  .filter-form .el-input,
  .filter-form .el-select {
    width: 100% !important;
  }
  .drawer-head {
    flex-direction: column;
  }
}
</style>
