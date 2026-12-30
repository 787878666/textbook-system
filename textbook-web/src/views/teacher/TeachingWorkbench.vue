<template>
  <div class="workbench-page">
    <el-card shadow="never">
      <el-tabs v-model="activeTab" @tab-change="onTabChange">
        <!-- 教材进度 -->
        <el-tab-pane label="教材进度" name="progress">
          <div class="section-head">
            <div>
              <div class="section-title">我的授课课程</div>
              <div class="section-tip">仅展示人数与进度，不展示任何学生个人金额；数据来自教务实时统计</div>
            </div>
            <el-button :loading="coursesLoading" @click="loadCourses()">刷新进度</el-button>
          </div>
          <el-alert v-if="coursesError" class="state-alert" type="error" title="课程进度加载失败" :closable="false" show-icon>
            <div class="alert-body">
              <span>{{ errorMessage(coursesError) }}</span>
              <el-button size="small" type="primary" plain :loading="coursesLoading" @click="loadCourses()">重试</el-button>
            </div>
          </el-alert>
          <div v-loading="coursesLoading" class="progress-wrap">
            <div v-if="courses.length" class="course-list">
              <el-card v-for="course in courses" :key="course.courseId ?? `${course.courseCode}-${course.semester}`" shadow="never" class="course-card">
                <template #header>
                  <div class="course-head">
                    <div>
                      <span class="course-name">{{ course.courseName }}</span>
                      <span class="course-meta">{{ course.courseCode }} · {{ course.semester }} · {{ course.className || '未绑定班级' }}</span>
                    </div>
                    <el-tag type="info" effect="plain">班级人数 {{ course.rosterCount ?? '-' }}</el-tag>
                  </div>
                </template>
                <div v-if="Array.isArray(course.items) && course.items.length" class="item-list">
                  <article v-for="item in course.items" :key="item.orderItemId ?? `${item.selectionId}-${item.textbookId}`" class="progress-item">
                    <div class="item-head">
                      <div class="item-main">
                        <div class="item-title">{{ item.title || '未命名教材' }}</div>
                        <div class="item-meta">版次 {{ item.edition || '-' }} · ISBN {{ item.isbn || '-' }} · 最晚用书日 {{ item.latestUseDate || '-' }}</div>
                        <div class="item-meta">{{ item.batchNo || '批次' }} · {{ batchStatusLabel(item.batchStatus) }} · {{ item.flowMode === 1 ? '分次履约' : '旧整笔' }} · 应确认人数 {{ item.rosterCount ?? course.rosterCount ?? '-' }}</div>
                      </div>
                      <el-button
                        type="primary"
                        plain
                        size="small"
                        :disabled="item.orderItemId == null || !reminderOptions(item).length"
                        @click="openReminder(item, course)"
                      >提醒催办</el-button>
                    </div>
                    <div class="metric-grid">
                      <div v-for="metric in teacherProgressMetrics(item)" :key="metric.key" class="metric-cell">
                        <span>{{ metric.label }}</span>
                        <strong>{{ metric.value }}</strong>
                      </div>
                    </div>
                    <div class="item-foot">
                      <span>已付新书 {{ item.paidNewCount ?? 0 }} 本 · 已付旧书 {{ item.paidOldCount ?? 0 }} 本 · 需采购 {{ item.procurementQty ?? 0 }} 本 · 新书可用 {{ item.newAvailable ?? 0 }} 本 · 旧书可用 {{ item.usedAvailable ?? 0 }} 本</span>
                      <span v-if="Number(item.questionCount) > 0" class="question-count">教材问题 {{ item.questionCount }} 条</span>
                    </div>
                  </article>
                </div>
                <el-empty v-else description="该课程暂无教材明细" :image-size="56" />
              </el-card>
            </div>
            <el-empty v-else-if="!coursesLoading && !coursesError" description="暂无授课课程数据" :image-size="80" />
          </div>
        </el-tab-pane>

        <!-- 教材问题答复 -->
        <el-tab-pane label="教材问题答复" name="questions">
          <div class="section-head">
            <div>
              <div class="section-title">教材问题答复</div>
              <div class="section-tip">查看学生提交的教材问题并答复，答复将进入需求时间线并通知学生</div>
            </div>
            <el-button :loading="questionsLoading" @click="loadQuestions">刷新问题</el-button>
          </div>
          <el-alert v-if="questionsError" class="state-alert" type="error" title="教材问题加载失败" :closable="false" show-icon>
            <div class="alert-body">
              <span>{{ errorMessage(questionsError) }}</span>
              <el-button size="small" type="primary" plain :loading="questionsLoading" @click="loadQuestions">重试</el-button>
            </div>
          </el-alert>
          <div v-loading="questionsLoading" class="question-layout">
            <template v-if="questions.length">
              <div class="question-list">
                <article
                  v-for="q in questions"
                  :key="questionId(q)"
                  class="question-card"
                  :class="{ active: selectedQuestion && String(questionId(selectedQuestion)) === String(questionId(q)) }"
                  @click="selectQuestion(q)"
                >
                  <div class="question-card-top">
                    <span class="question-card-title">{{ q.title || '教材问题' }}</span>
                    <el-tag size="small" :type="caseStatusType(q.status)">{{ q.statusName || caseStatusLabel(q.status) }}</el-tag>
                  </div>
                  <div class="cell-sub">{{ q.studentName || '-' }}（{{ q.studentUsername || '-' }}） · {{ q.courseName || '-' }}</div>
                  <div class="cell-sub">{{ formatDateTime(q.createdAt || q.updatedAt) }}</div>
                </article>
              </div>
              <div v-if="selectedQuestion" class="question-detail">
                <div class="detail-head">
                  <div class="detail-title">{{ selectedQuestion.title || '教材问题' }}</div>
                  <el-tag :type="caseStatusType(selectedQuestion.status)">{{ selectedQuestion.statusName || caseStatusLabel(selectedQuestion.status) }}</el-tag>
                </div>
                <div class="cell-sub detail-sub">
                  学生：{{ selectedQuestion.studentName || '-' }}（{{ selectedQuestion.studentUsername || '-' }}） · 课程：{{ selectedQuestion.courseName || '-' }}
                </div>
                <section class="detail-section">
                  <div class="section-label">问题描述</div>
                  <div class="section-text">{{ selectedQuestion.description || '（未填写）' }}</div>
                </section>
                <section v-if="selectedQuestion.teacherReply" class="detail-section reply-box">
                  <div class="section-label">已提交的教师答复</div>
                  <div class="section-text">{{ selectedQuestion.teacherReply }}</div>
                </section>
                <section class="detail-section">
                  <div class="section-label">处理时间线</div>
                  <el-timeline v-if="questionEvents.length" class="event-timeline">
                    <el-timeline-item v-for="event in questionEvents" :key="event.id ?? `${event.createdAt}-${event.action}`" :timestamp="formatDateTime(event.createdAt)" placement="top">
                      <div class="event-title">{{ event.actionName || event.action || '进度更新' }}<span v-if="event.actorRole" class="event-role">{{ roleLabel(event.actorRole) }}</span></div>
                      <div v-if="event.note" class="event-note">{{ event.note }}</div>
                    </el-timeline-item>
                  </el-timeline>
                  <div v-else class="muted">暂无处理记录</div>
                </section>
                <section class="reply-panel">
                  <div class="section-label">我的答复</div>
                  <el-input v-model="replyText" type="textarea" :rows="4" maxlength="1000" show-word-limit placeholder="填写教材问题答复，必填" />
                  <div class="form-actions">
                    <el-button type="primary" :loading="replying" :disabled="replying" @click="submitReply">提交答复</el-button>
                  </div>
                </section>
              </div>
            </template>
            <el-empty v-else-if="!questionsLoading && !questionsError" description="暂无教材问题" :image-size="76" />
          </div>
        </el-tab-pane>

        <!-- 复用书单 -->
        <el-tab-pane label="复用书单" name="reuse">
          <div class="section-head">
            <div>
              <div class="section-title">复用书单</div>
              <div class="section-tip">选择已有教材复用到另一门课程，生成待审核教材申报</div>
            </div>
            <el-button :loading="reusableLoading" @click="loadReusable">刷新可复用书单</el-button>
          </div>
          <el-alert v-if="reusableError" class="state-alert" type="error" title="可复用书单加载失败" :closable="false" show-icon>
            <div class="alert-body">
              <span>{{ errorMessage(reusableError) }}</span>
              <el-button size="small" type="primary" plain :loading="reusableLoading" @click="loadReusable">重试</el-button>
            </div>
          </el-alert>
          <el-alert v-if="coursesError" class="state-alert" type="warning" title="目标课程数据加载失败" :closable="false" show-icon>
            <div class="alert-body">
              <span>{{ errorMessage(coursesError) }}</span>
              <el-button size="small" type="primary" plain :loading="coursesLoading" @click="loadCourses()">重试加载课程</el-button>
            </div>
          </el-alert>
          <div v-loading="reusableLoading" class="reuse-layout">
            <el-card shadow="never" class="form-card">
              <template #header><span class="section-title">发起复用</span></template>
              <el-form label-width="92px" @submit.prevent>
                <el-form-item label="源教材" required>
                  <el-select v-model="reuseForm.sourceSelectionId" filterable placeholder="选择可复用的源教材" style="width: 100%" @change="onReuseSourceChange">
                    <el-option v-for="item in reusable" :key="sourceIdOf(item)" :label="reusableLabel(item)" :value="sourceIdOf(item)" />
                  </el-select>
                </el-form-item>
                <el-form-item v-if="selectedReuseSource" label="源教材信息">
                  <div class="source-info">
                    {{ selectedReuseSource.textbookTitle || selectedReuseSource.title || '-' }}
                    <span class="cell-sub">{{ reusableMeta(selectedReuseSource) }}</span>
                  </div>
                </el-form-item>
                <el-form-item label="目标课程" required>
                  <el-select v-model="reuseForm.targetCourseId" filterable :disabled="!reuseForm.sourceSelectionId" placeholder="选择本人其他课程" style="width: 100%">
                    <el-option v-for="course in targetCourseOptions" :key="course.courseId" :label="`${course.courseName}（${course.courseCode} · ${course.semester} · ${course.className || '未绑定班级'}）`" :value="course.courseId" />
                  </el-select>
                  <div class="form-tip">已排除与源教材同课程或同学期的课程，最终由后端校验。</div>
                </el-form-item>
                <el-form-item label="复用说明">
                  <el-input v-model="reuseForm.reason" type="textarea" :rows="3" maxlength="500" show-word-limit placeholder="选填，说明复用原因" />
                </el-form-item>
              </el-form>
              <div class="form-actions">
                <el-button type="primary" :loading="reuseSubmitting" :disabled="reuseSubmitting" @click="submitReuse">生成待审核申报</el-button>
              </div>
            </el-card>
            <el-card shadow="never" class="form-card">
              <template #header><span class="section-title">可复用教材（{{ reusable.length }}）</span></template>
              <div v-if="reusable.length" class="reuse-list">
                <article v-for="item in reusable" :key="sourceIdOf(item)" class="reuse-item" :class="{ active: String(reuseForm.sourceSelectionId) === String(sourceIdOf(item)) }">
                  <div class="reuse-main">
                    <div class="cell-main">《{{ item.textbookTitle || item.title || '未命名教材' }}》</div>
                    <div class="cell-sub">{{ reusableLabel(item) }}</div>
                    <div class="cell-sub">{{ reusableMeta(item) }}</div>
                  </div>
                  <el-button type="primary" link @click="pickReuseSource(item)">{{ String(reuseForm.sourceSelectionId) === String(sourceIdOf(item)) ? '已选择' : '选择' }}</el-button>
                </article>
              </div>
              <el-empty v-else-if="!reusableLoading && !reusableError" description="暂无可复用教材" :image-size="70" />
            </el-card>
          </div>
        </el-tab-pane>

        <!-- 教材新增申请 -->
        <el-tab-pane label="教材新增申请" name="newTextbook">
          <div class="section-head">
            <div>
              <div class="section-title">教材新增申请</div>
              <div class="section-tip">为本人课程申请新增教材，提交后等待教务审核</div>
            </div>
            <el-button :loading="textbookRequestsLoading" @click="loadTextbookRequests">刷新申请记录</el-button>
          </div>
          <el-alert v-if="coursesError" class="state-alert" type="warning" title="课程数据加载失败" :closable="false" show-icon>
            <div class="alert-body">
              <span>{{ errorMessage(coursesError) }}</span>
              <el-button size="small" type="primary" plain :loading="coursesLoading" @click="loadCourses()">重试加载课程</el-button>
            </div>
          </el-alert>
          <el-card shadow="never" class="block form-card">
            <template #header><span class="section-title">填写新增申请</span></template>
            <el-form label-width="92px" @submit.prevent>
              <div class="form-grid">
                <el-form-item label="目标课程" required>
                  <el-select v-model="newForm.courseId" filterable placeholder="选择本人授课课程" style="width: 100%">
                    <el-option v-for="course in courses" :key="course.courseId" :label="`${course.courseName}（${course.courseCode} · ${course.semester}）`" :value="course.courseId" />
                  </el-select>
                </el-form-item>
                <el-form-item label="教材名称" required>
                  <el-input v-model="newForm.title" maxlength="150" placeholder="教材名称" />
                </el-form-item>
                <el-form-item label="作者">
                  <el-input v-model="newForm.author" maxlength="100" placeholder="作者" />
                </el-form-item>
                <el-form-item label="ISBN" required>
                  <el-input v-model="newForm.isbn" maxlength="50" placeholder="ISBN" />
                </el-form-item>
                <el-form-item label="出版社">
                  <el-input v-model="newForm.publisher" maxlength="100" placeholder="出版社" />
                </el-form-item>
                <el-form-item label="版次">
                  <el-input v-model="newForm.edition" maxlength="50" placeholder="如 第3版" />
                </el-form-item>
                <el-form-item label="价格（元）" required>
                  <el-input-number v-model="newForm.price" :min="0" :precision="2" :step="1" controls-position="right" style="width: 100%" />
                </el-form-item>
              </div>
              <el-form-item label="申请理由" required>
                <el-input v-model="newForm.reason" type="textarea" :rows="3" maxlength="500" show-word-limit placeholder="说明新增教材的原因" />
              </el-form-item>
            </el-form>
            <div class="form-actions">
              <el-button type="primary" :loading="newSubmitting" :disabled="newSubmitting" @click="submitNewTextbook">提交新增申请</el-button>
            </div>
          </el-card>
          <el-alert v-if="textbookRequestsError" class="state-alert" type="error" title="新增申请记录加载失败" :closable="false" show-icon>
            <div class="alert-body">
              <span>{{ errorMessage(textbookRequestsError) }}</span>
              <el-button size="small" type="primary" plain :loading="textbookRequestsLoading" @click="loadTextbookRequests">重试</el-button>
            </div>
          </el-alert>
          <el-card shadow="never" class="form-card">
            <template #header><span class="section-title">我的新增申请记录（{{ textbookRequests.length }}）</span></template>
            <div class="table-wrap">
              <el-table v-loading="textbookRequestsLoading" :data="textbookRequests" border stripe size="small" empty-text="暂无教材新增申请">
                <el-table-column label="教材" min-width="180">
                  <template #default="{ row }">
                    <div class="cell-main">{{ requestTitle(row) }}</div>
                    <div class="cell-sub">{{ requestBookMeta(row) }}</div>
                  </template>
                </el-table-column>
                <el-table-column label="课程" min-width="135">
                  <template #default="{ row }">{{ row.courseName || courseNameOf(row) }}</template>
                </el-table-column>
                <el-table-column label="价格" width="90" align="right">
                  <template #default="{ row }">{{ serverAmount(requestPrice(row)) }}</template>
                </el-table-column>
                <el-table-column label="申请理由" min-width="150">
                  <template #default="{ row }"><div class="clamp-2">{{ row.reason || '-' }}</div></template>
                </el-table-column>
                <el-table-column label="状态" width="96" align="center">
                  <template #default="{ row }"><el-tag :type="requestStatusType(row)">{{ requestStatusText(row) }}</el-tag></template>
                </el-table-column>
                <el-table-column label="审核意见" min-width="150">
                  <template #default="{ row }">{{ reviewCommentOf(row) }}</template>
                </el-table-column>
                <el-table-column label="提交时间" width="140">
                  <template #default="{ row }">{{ formatDateTime(requestTime(row)) }}</template>
                </el-table-column>
              </el-table>
            </div>
          </el-card>
        </el-tab-pane>

        <!-- 换版申请 -->
        <el-tab-pane label="换版申请" name="edition">
          <div class="section-head">
            <div>
              <div class="section-title">教材换版申请</div>
              <div class="section-tip">为已通过的教材选用申请更换新版教材</div>
            </div>
            <el-button :loading="editionRequestsLoading" @click="loadEditionRequests">刷新换版记录</el-button>
          </div>
          <el-alert
            class="state-alert"
            type="info"
            :closable="false"
            show-icon
            title="换版不覆盖旧版本和已付款订单；审核通过后仅后续批次使用新版。"
          />
          <el-alert v-if="ownSelectionsError" class="state-alert" type="warning" title="本人教材列表加载失败" :closable="false" show-icon>
            <div class="alert-body">
              <span>{{ errorMessage(ownSelectionsError) }}</span>
              <el-button size="small" type="primary" plain :loading="selectionsLoading" @click="loadOwnSelections">重试</el-button>
            </div>
          </el-alert>
          <el-card shadow="never" class="block form-card">
            <template #header><span class="section-title">填写换版申请</span></template>
            <el-form label-width="100px" @submit.prevent>
              <el-form-item label="原教材选用" required>
                <el-select v-model="editionForm.selectionId" filterable placeholder="选择本人已通过的教材选用" style="width: 100%" @change="onEditionSelectionChange">
                  <el-option v-for="item in ownSelections" :key="item.id" :label="selectionLabel(item)" :value="item.id" />
                </el-select>
              </el-form-item>
              <el-form-item label="新教材" required>
                <el-select v-model="editionForm.newTextbookId" filterable :loading="newOptionsLoading" :disabled="!editionForm.selectionId" placeholder="选择新版教材" style="width: 100%">
                  <el-option v-for="book in filteredNewTextbookOptions" :key="book.id" :label="textbookOptionLabel(book)" :value="book.id" />
                </el-select>
                <div v-if="newOptionsError" class="form-error">
                  {{ errorMessage(newOptionsError) }}
                  <el-button type="primary" link :loading="newOptionsLoading" @click="loadTextbookOptions">重试</el-button>
                </div>
                <div v-else class="form-tip">候选新教材来自教材基础库，最终由后端校验。</div>
              </el-form-item>
              <el-form-item label="换版原因" required>
                <el-input v-model="editionForm.reason" type="textarea" :rows="3" maxlength="500" show-word-limit placeholder="必填，说明换版原因" />
              </el-form-item>
            </el-form>
            <div class="form-actions">
              <el-button type="primary" :loading="editionSubmitting" :disabled="editionSubmitting" @click="submitEdition">提交换版申请</el-button>
            </div>
          </el-card>
          <el-alert v-if="editionRequestsError" class="state-alert" type="error" title="换版申请记录加载失败" :closable="false" show-icon>
            <div class="alert-body">
              <span>{{ errorMessage(editionRequestsError) }}</span>
              <el-button size="small" type="primary" plain :loading="editionRequestsLoading" @click="loadEditionRequests">重试</el-button>
            </div>
          </el-alert>
          <el-card shadow="never" class="form-card">
            <template #header><span class="section-title">我的换版申请记录（{{ editionRequests.length }}）</span></template>
            <div class="table-wrap">
              <el-table v-loading="editionRequestsLoading" :data="editionRequests" border stripe size="small" empty-text="暂无教材换版申请">
                <el-table-column label="原教材" min-width="170">
                  <template #default="{ row }">
                    <div class="cell-main">{{ editionOldTitle(row) }}</div>
                    <div class="cell-sub">{{ row.courseName || courseNameOf(row) }}</div>
                  </template>
                </el-table-column>
                <el-table-column label="新教材" min-width="190">
                  <template #default="{ row }">
                    <div class="cell-main">{{ editionNewTitle(row) }}</div>
                    <div class="cell-sub">{{ editionNewMeta(row) }}</div>
                  </template>
                </el-table-column>
                <el-table-column label="换版原因" min-width="160">
                  <template #default="{ row }"><div class="clamp-2">{{ row.reason || '-' }}</div></template>
                </el-table-column>
                <el-table-column label="状态" width="96" align="center">
                  <template #default="{ row }"><el-tag :type="requestStatusType(row)">{{ requestStatusText(row) }}</el-tag></template>
                </el-table-column>
                <el-table-column label="审核意见" min-width="150">
                  <template #default="{ row }">{{ reviewCommentOf(row) }}</template>
                </el-table-column>
                <el-table-column label="提交时间" width="140">
                  <template #default="{ row }">{{ formatDateTime(requestTime(row)) }}</template>
                </el-table-column>
              </el-table>
            </div>
          </el-card>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <el-dialog v-model="reminderVisible" title="提醒催办" width="560px" :close-on-click-modal="false" destroy-on-close>
      <el-alert
        v-if="reminderTarget"
        class="state-alert"
        type="info"
        :closable="false"
        show-icon
        :title="`${reminderTarget.courseName || ''} ·《${reminderTarget.title || '教材'}》`"
        description="提醒将通过站内通知发送给符合该类型的实际对象，发送人数以服务端返回为准。"
      />
      <el-form label-width="90px" @submit.prevent>
        <el-form-item label="催办类型" required>
          <el-select v-model="reminderForm.type" style="width: 100%">
            <el-option v-for="item in reminderTarget?.options || []" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="提醒消息" required>
          <el-input v-model="reminderForm.message" type="textarea" :rows="4" maxlength="500" show-word-limit placeholder="请填写要发送的提醒内容" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="reminderSubmitting" @click="reminderVisible = false">取消</el-button>
        <el-button type="primary" :loading="reminderSubmitting" @click="submitReminder">发送提醒</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import request from '@/utils/request'
import { errorText } from '@/utils/loadErrors'
import { extractList, formatDateTime, serverAmount, teacherProgressMetrics } from '@/utils/phase2'

const REMINDER_TYPES = [
  { value: 'UNRESPONSIVE', label: '未响应' },
  { value: 'UNPAID', label: '未付' },
  { value: 'PICKUP', label: '已付未领' },
  { value: 'GAP', label: '采购缺口' }
]

const activeTab = ref('progress')
const loaded = reactive({ questions: false, reusable: false, textbook: false, edition: false })
const courses = ref([])
const coursesLoading = ref(false)
const coursesError = ref(null)

function errorMessage(err) {
  return errorText(err) || '请稍后重试'
}

function caseStatusLabel(status) {
  return { SUBMITTED: '待受理', ACCEPTED: '已受理', NEED_INFO: '待补充', RESOLVED: '已处理', REJECTED: '已驳回', CLOSED: '已关闭' }[status] || status || '-'
}

function caseStatusType(status) {
  return { SUBMITTED: 'warning', ACCEPTED: 'primary', NEED_INFO: 'warning', RESOLVED: 'success', REJECTED: 'danger', CLOSED: 'info' }[status] || 'info'
}

function roleLabel(role) {
  return { STUDENT: '学生', TEACHER: '教师', ADMIN: '教务' }[role] || role || ''
}

function batchStatusLabel(status) {
  return { 0: '草稿', 1: '征订中', 2: '已截止', 3: '已完成' }[status] || status || '-'
}

async function loadCourses(force = true) {
  if (coursesLoading.value) return
  if (!force && courses.value.length) return
  coursesLoading.value = true
  try {
    const data = await request.get('/teacher/workspace/courses')
    courses.value = extractList(data).map(course => ({
      ...course,
      items: Array.isArray(course?.items) ? course.items : []
    }))
    coursesError.value = null
  } catch (err) {
    coursesError.value = err || new Error('加载授课课程失败')
  } finally {
    coursesLoading.value = false
  }
}

// ---------- 提醒催办 ----------
const reminderVisible = ref(false)
const reminderSubmitting = ref(false)
const reminderTarget = ref(null)
const reminderForm = reactive({ type: 'UNRESPONSIVE', message: '' })

function reminderOptions(item) {
  if (item.batchStatus === 0 || item.batchStatus === 3) return []
  return REMINDER_TYPES.filter(({ value }) => {
    if (value === 'GAP') return item.shortageQty > 0
    if (value === 'PICKUP') return item.batchStatus === 2 && item.paidCount > item.deliveredCount
    if (item.batchStatus !== 1) return false
    return value === 'UNRESPONSIVE' ? item.unresponsiveCount > 0 : item.unpaidCount > 0
  })
}

function openReminder(item, course) {
  const options = reminderOptions(item)
  if (!options.length) return
  reminderTarget.value = {
    options,
    orderItemId: item.orderItemId,
    title: item.title,
    courseName: course.courseName
  }
  reminderForm.type = options[0].value
  reminderForm.message = ''
  reminderVisible.value = true
}

async function submitReminder() {
  if (reminderSubmitting.value || !reminderTarget.value) return
  if (!reminderForm.type) return ElMessage.warning('请选择催办类型')
  if (!reminderForm.message.trim()) return ElMessage.warning('请填写提醒消息')
  reminderSubmitting.value = true
  try {
    const res = await request.post('/teacher/workspace/reminders', {
      orderItemId: reminderTarget.value.orderItemId,
      type: reminderForm.type,
      message: reminderForm.message.trim()
    })
    ElMessage.success(`提醒已发送，实际通知 ${Number(res?.recipientCount) || 0} 人`)
    reminderVisible.value = false
  } catch {
    // 请求拦截器已提示错误，保留填写内容
  } finally {
    reminderSubmitting.value = false
  }
}

// ---------- 教材问题答复 ----------
const questions = ref([])
const questionsLoading = ref(false)
const questionsError = ref(null)
const selectedQuestion = ref(null)
const replyText = ref('')
const replying = ref(false)

const questionEvents = computed(() => Array.isArray(selectedQuestion.value?.events) ? selectedQuestion.value.events : [])

function questionId(q) {
  return q?.caseId ?? q?.id
}

function syncSelectedQuestion() {
  if (!selectedQuestion.value) {
    if (questions.value.length) selectedQuestion.value = questions.value[0]
    return
  }
  const id = questionId(selectedQuestion.value)
  const found = questions.value.find(q => String(questionId(q)) === String(id))
  selectedQuestion.value = found || questions.value[0] || null
}

async function loadQuestions() {
  questionsLoading.value = true
  try {
    const data = await request.get('/teacher/workspace/questions')
    questions.value = extractList(data)
    questionsError.value = null
    loaded.questions = true
    syncSelectedQuestion()
  } catch (err) {
    questionsError.value = err || new Error('加载教材问题失败')
  } finally {
    questionsLoading.value = false
  }
}

function selectQuestion(q) {
  selectedQuestion.value = q
  replyText.value = ''
}

async function submitReply() {
  if (replying.value || !selectedQuestion.value) return
  const note = replyText.value.trim()
  if (!note) return ElMessage.warning('请填写答复内容')
  replying.value = true
  try {
    await request.post(`/teacher/workspace/questions/${questionId(selectedQuestion.value)}/reply`, { note })
    ElMessage.success('答复已提交')
    replyText.value = ''
    await loadQuestions()
  } catch {
    // 请求拦截器已提示错误，保留填写内容
  } finally {
    replying.value = false
  }
}

// ---------- 复用书单 ----------
const reusable = ref([])
const reusableLoading = ref(false)
const reusableError = ref(null)
const reuseSubmitting = ref(false)
const reuseForm = reactive({ sourceSelectionId: null, targetCourseId: null, reason: '' })

function sourceIdOf(row) {
  return row?.sourceSelectionId ?? row?.selectionId ?? row?.id
}

function reusableLabel(row) {
  const course = row?.courseName || row?.sourceCourseName || '源课程'
  const title = row?.textbookTitle || row?.title || '未命名教材'
  const semester = row?.semester || row?.sourceSemester || ''
  return `${course} ·《${title}》${semester ? ' · ' + semester : ''}`
}

function reusableMeta(row) {
  const parts = [row?.isbn, row?.edition, row?.publisher, row?.teacherName].filter(Boolean)
  return parts.length ? parts.join(' · ') : '-'
}

const selectedReuseSource = computed(() => reusable.value.find(item => String(sourceIdOf(item)) === String(reuseForm.sourceSelectionId)) || null)
const targetCourseOptions = computed(() => {
  const source = selectedReuseSource.value
  if (!source) return courses.value
  const sourceCourseId = source.courseId ?? source.sourceCourseId
  const sourceSemester = source.semester || source.sourceSemester
  return courses.value.filter((course) => {
    if (sourceCourseId != null && String(course.courseId) === String(sourceCourseId)) return false
    if (sourceSemester && course.semester === sourceSemester) return false
    return true
  })
})

async function loadReusable() {
  reusableLoading.value = true
  try {
    const data = await request.get('/teacher/workspace/reusable')
    reusable.value = extractList(data)
    reusableError.value = null
    loaded.reusable = true
  } catch (err) {
    reusableError.value = err || new Error('加载可复用书单失败')
  } finally {
    reusableLoading.value = false
  }
}

function pickReuseSource(item) {
  reuseForm.sourceSelectionId = sourceIdOf(item)
  onReuseSourceChange()
}

function onReuseSourceChange() {
  if (reuseForm.targetCourseId != null && !targetCourseOptions.value.some(course => String(course.courseId) === String(reuseForm.targetCourseId))) {
    reuseForm.targetCourseId = null
  }
}

async function submitReuse() {
  if (reuseSubmitting.value) return
  if (reuseForm.sourceSelectionId == null) return ElMessage.warning('请选择源教材')
  if (reuseForm.targetCourseId == null) return ElMessage.warning('请选择目标课程')
  reuseSubmitting.value = true
  try {
    const res = await request.post('/teacher/workspace/reuse', {
      sourceSelectionId: reuseForm.sourceSelectionId,
      targetCourseId: reuseForm.targetCourseId,
      reason: reuseForm.reason.trim() || null
    })
    ElMessage.success(`已生成待审核申报${res?.id != null ? `（#${res.id}）` : ''}，请留意审核结果`)
    reuseForm.sourceSelectionId = null
    reuseForm.targetCourseId = null
    reuseForm.reason = ''
    await Promise.all([loadCourses(), loadReusable(), loadTextbookRequests()])
  } catch {
    // 请求拦截器已提示错误，保留填写内容
  } finally {
    reuseSubmitting.value = false
  }
}

// ---------- 教师申请列表 / 状态展示 ----------
const textbookRequests = ref([])
const textbookRequestsLoading = ref(false)
const textbookRequestsError = ref(null)
const editionRequests = ref([])
const editionRequestsLoading = ref(false)
const editionRequestsError = ref(null)

function requestTitle(row) {
  return row?.title || row?.textbookTitle || row?.bookTitle || row?.newTextbookTitle || row?.name || '未命名教材'
}

function requestBookMeta(row) {
  const parts = [row?.author, row?.publisher, row?.edition, row?.isbn].filter(Boolean)
  return parts.length ? parts.join(' · ') : '-'
}

function requestPrice(row) {
  return row?.price ?? row?.estimatedPrice ?? row?.textbookPrice ?? null
}

function requestTime(row) {
  return row?.createdAt || row?.submitTime || row?.applyTime || row?.updatedAt
}

function courseNameOf(row) {
  return row?.courseName || row?.course?.courseName || row?.selection?.courseName || '-'
}

function isPending(row) {
  if (!row) return false
  if (row.status === 0 || row.status === '0') return true
  if (typeof row.status === 'string' && ['PENDING', 'SUBMITTED', 'WAIT_REVIEW'].includes(row.status.toUpperCase())) return true
  return typeof row.statusName === 'string' && row.statusName.includes('待审核')
}

function requestStatusText(row) {
  if (row?.statusName) return row.statusName
  if (isPending(row)) return '待审核'
  const status = String(row?.status ?? '').toUpperCase()
  if (row?.status === 1 || status === '1' || ['APPROVED', 'PASSED', 'PASS'].includes(status)) return '已通过'
  if (row?.status === 2 || status === '2' || ['REJECTED', 'REJECT'].includes(status)) return '已驳回'
  return row?.status ?? '-'
}

function requestStatusType(row) {
  if (isPending(row)) return 'warning'
  const text = `${requestStatusText(row)} ${row?.status ?? ''}`.toUpperCase()
  if (text.includes('通过') || text.includes('APPROV') || text.includes('PASS') || row?.status === 1) return 'success'
  if (text.includes('驳回') || text.includes('REJECT') || row?.status === 2) return 'danger'
  return 'info'
}

function reviewCommentOf(row) {
  return row?.reviewComment || row?.latestReviewComment || row?.comment || row?.reviewOpinion || row?.auditComment || '-'
}

async function loadTextbookRequests() {
  textbookRequestsLoading.value = true
  try {
    const data = await request.get('/teacher/workspace/textbook-requests')
    textbookRequests.value = extractList(data)
    textbookRequestsError.value = null
    loaded.textbook = true
  } catch (err) {
    textbookRequestsError.value = err || new Error('加载新增申请记录失败')
  } finally {
    textbookRequestsLoading.value = false
  }
}

async function loadEditionRequests() {
  editionRequestsLoading.value = true
  try {
    const data = await request.get('/teacher/workspace/edition-requests')
    editionRequests.value = extractList(data)
    editionRequestsError.value = null
    loaded.edition = true
  } catch (err) {
    editionRequestsError.value = err || new Error('加载换版申请记录失败')
  } finally {
    editionRequestsLoading.value = false
  }
}

// ---------- 新增申请 ----------
const newSubmitting = ref(false)
const newForm = reactive({ courseId: null, title: '', author: '', isbn: '', publisher: '', edition: '', price: null, reason: '' })

async function submitNewTextbook() {
  if (newSubmitting.value) return
  if (newForm.courseId == null) return ElMessage.warning('请选择目标课程')
  if (!newForm.title.trim()) return ElMessage.warning('请填写教材名称')
  if (!newForm.isbn.trim()) return ElMessage.warning('请填写 ISBN')
  if (newForm.price == null || !Number.isFinite(Number(newForm.price)) || Number(newForm.price) < 0) return ElMessage.warning('请填写不小于 0 的价格')
  if (!newForm.reason.trim()) return ElMessage.warning('请填写申请理由')
  newSubmitting.value = true
  try {
    await request.post('/teacher/workspace/textbook-requests', {
      courseId: newForm.courseId,
      title: newForm.title.trim(),
      author: newForm.author.trim() || null,
      isbn: newForm.isbn.trim(),
      publisher: newForm.publisher.trim() || null,
      edition: newForm.edition.trim() || null,
      price: Number(newForm.price),
      reason: newForm.reason.trim()
    })
    ElMessage.success('教材新增申请已提交，请等待教务审核')
    Object.assign(newForm, { courseId: null, title: '', author: '', isbn: '', publisher: '', edition: '', price: null, reason: '' })
    await Promise.all([loadTextbookRequests(), loadCourses()])
  } catch {
    // 请求拦截器已提示错误，保留填写内容
  } finally {
    newSubmitting.value = false
  }
}

// ---------- 换版申请 ----------
const ownSelections = ref([])
const selectionsLoading = ref(false)
const ownSelectionsError = ref(null)
const newTextbookOptions = ref([])
const newOptionsLoading = ref(false)
const newOptionsError = ref(null)
const editionSubmitting = ref(false)
const editionForm = reactive({ selectionId: null, newTextbookId: null, reason: '' })

const filteredNewTextbookOptions = computed(() => {
  const source = ownSelections.value.find(item => String(item.id) === String(editionForm.selectionId))
  const oldId = source?.textbookId ?? source?.newTextbookId
  if (oldId == null) return newTextbookOptions.value
  return newTextbookOptions.value.filter(book => String(book.id) !== String(oldId))
})

function selectionLabel(row) {
  const title = row?.textbookTitle || row?.title || '未命名教材'
  return `${row?.courseName || '课程'} ·《${title}》${row?.semester ? ' · ' + row.semester : ''}`
}

function textbookOptionLabel(book) {
  const meta = [book?.isbn, book?.edition, book?.publisher].filter(Boolean).join(' · ')
  const price = book?.price != null && book?.price !== '' ? ` · ${serverAmount(book.price)}` : ''
  return `${book?.title || '未命名教材'}${meta ? '（' + meta + '）' : ''}${price}`
}

async function loadOwnSelections() {
  selectionsLoading.value = true
  try {
    const data = await request.get('/teacher/selections', { params: { status: 1, size: 100 } })
    ownSelections.value = extractList(data)
    ownSelectionsError.value = null
  } catch (err) {
    ownSelectionsError.value = err || new Error('加载本人教材失败')
  } finally {
    selectionsLoading.value = false
  }
}

async function loadTextbookOptions() {
  newOptionsLoading.value = true
  try {
    const data = await request.get('/teacher/selections/options/textbooks')
    newTextbookOptions.value = extractList(data)
    newOptionsError.value = null
  } catch (err) {
    newOptionsError.value = err || new Error('加载新版教材选项失败')
  } finally {
    newOptionsLoading.value = false
  }
}

function onEditionSelectionChange() {
  if (editionForm.newTextbookId != null && !filteredNewTextbookOptions.value.some(book => String(book.id) === String(editionForm.newTextbookId))) {
    editionForm.newTextbookId = null
  }
}

function editionOldTitle(row) {
  return row?.oldTitle || row?.oldTextbookTitle || row?.originalTextbookTitle || row?.currentTextbookTitle || row?.textbookTitle || row?.selection?.textbookTitle || '-'
}

function editionNewTitle(row) {
  return row?.newTextbookTitle || row?.targetTextbookTitle || row?.newTitle || row?.proposedTextbookTitle || row?.newBookTitle || row?.textbook?.title || '-'
}

function editionNewMeta(row) {
  const parts = [row?.newIsbn || row?.targetIsbn, row?.newEdition || row?.targetEdition, row?.newPublisher || row?.targetPublisher].filter(Boolean)
  return parts.length ? parts.join(' · ') : '-'
}

async function submitEdition() {
  if (editionSubmitting.value) return
  if (editionForm.selectionId == null) return ElMessage.warning('请选择原教材选用')
  if (editionForm.newTextbookId == null) return ElMessage.warning('请选择新教材')
  if (!editionForm.reason.trim()) return ElMessage.warning('请填写换版原因')
  editionSubmitting.value = true
  try {
    await request.post('/teacher/workspace/edition-requests', {
      selectionId: editionForm.selectionId,
      newTextbookId: editionForm.newTextbookId,
      reason: editionForm.reason.trim()
    })
    ElMessage.success('换版申请已提交，通过后仅后续批次使用新版')
    Object.assign(editionForm, { selectionId: null, newTextbookId: null, reason: '' })
    await Promise.all([loadEditionRequests(), loadOwnSelections()])
  } catch {
    // 请求拦截器已提示错误，保留填写内容
  } finally {
    editionSubmitting.value = false
  }
}

// ---------- Tab lazy load ----------
function onTabChange(name) {
  if (name === 'progress') loadCourses(true)
  if (name === 'questions' && !loaded.questions) loadQuestions()
  if (name === 'reuse') {
    loadCourses(false)
    loadReusable()
  }
  if (name === 'newTextbook') {
    loadCourses(false)
    loadTextbookRequests()
  }
  if (name === 'edition') {
    loadOwnSelections()
    loadTextbookOptions()
    loadEditionRequests()
  }
}

onMounted(() => {
  loadCourses()
})
</script>

<style scoped>
.workbench-page {
  max-width: 1340px;
}
.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}
.section-title {
  color: #303133;
  font-size: 15px;
  font-weight: 600;
}
.section-tip {
  color: #909399;
  font-size: 12px;
  margin-top: 3px;
  line-height: 18px;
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
.block {
  margin-bottom: 14px;
}
.progress-wrap {
  min-height: 100px;
}
.course-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.course-card {
  border-radius: 8px;
}
.course-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.course-name {
  color: #303133;
  font-weight: 600;
  font-size: 16px;
  margin-right: 10px;
}
.course-meta {
  color: #909399;
  font-size: 12px;
}
.item-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.progress-item {
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  padding: 12px;
  background: #ffffff;
}
.item-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 12px;
  flex-wrap: wrap;
}
.item-main {
  min-width: 0;
  flex: 1;
}
.item-title {
  color: #303133;
  font-weight: 600;
  font-size: 15px;
  line-height: 22px;
}
.item-meta {
  color: #909399;
  font-size: 12px;
  line-height: 19px;
}
.metric-grid {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 8px;
  margin-top: 10px;
}
.metric-cell {
  background: #fafcff;
  border: 1px solid #edf2f8;
  border-radius: 6px;
  padding: 8px 10px;
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}
.metric-cell span {
  color: #909399;
  font-size: 11px;
}
.metric-cell strong {
  color: #303133;
  font-size: 18px;
  line-height: 24px;
}
.item-foot {
  display: flex;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  color: #909399;
  font-size: 12px;
  line-height: 20px;
  margin-top: 9px;
}
.question-count {
  color: #e6a23c;
}
.question-layout {
  min-height: 240px;
  display: grid;
  grid-template-columns: minmax(260px, 0.9fr) minmax(0, 1.4fr);
  gap: 14px;
}
.question-layout > .el-empty {
  grid-column: 1 / -1;
}
.question-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 640px;
  overflow-y: auto;
}
.question-card {
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  padding: 11px 12px;
  cursor: pointer;
  background: #ffffff;
}
.question-card.active {
  border-color: #409eff;
  background: #f4f9ff;
  box-shadow: 0 2px 8px rgba(64, 158, 255, 0.12);
}
.question-card-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 5px;
}
.question-card-title {
  color: #303133;
  font-weight: 600;
  line-height: 21px;
  word-break: break-word;
}
.question-detail {
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  padding: 14px;
  background: #ffffff;
  min-width: 0;
}
.detail-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
}
.detail-title {
  color: #303133;
  font-size: 17px;
  font-weight: 600;
  line-height: 25px;
  word-break: break-word;
}
.detail-sub {
  margin-top: 4px;
  margin-bottom: 12px;
}
.detail-section {
  margin-bottom: 12px;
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
  line-height: 22px;
  white-space: pre-line;
  word-break: break-word;
}
.reply-box {
  padding: 10px 12px;
  border-left: 3px solid #409eff;
  background: #f4f9ff;
  border-radius: 4px;
}
.event-timeline {
  padding-left: 4px;
  margin-top: 6px;
}
.event-title {
  color: #303133;
  font-weight: 500;
  font-size: 13px;
}
.event-role {
  color: #909399;
  font-size: 12px;
  margin-left: 6px;
}
.event-note {
  color: #606266;
  font-size: 12px;
  line-height: 20px;
  white-space: pre-line;
  margin-top: 2px;
}
.reply-panel {
  border-top: 1px solid #ebeef5;
  padding-top: 12px;
}
.form-actions {
  display: flex;
  justify-content: flex-end;
  margin-top: 10px;
}
.form-actions .el-button + .el-button {
  margin-left: 0;
}
.reuse-layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: 14px;
  align-items: start;
}
.form-card {
  border-radius: 8px;
}
.reuse-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  max-height: 430px;
  overflow-y: auto;
}
.reuse-item {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
  border: 1px solid #e4e7ed;
  border-radius: 7px;
  padding: 10px;
}
.reuse-item.active {
  border-color: #409eff;
  background: #f4f9ff;
}
.reuse-main {
  min-width: 0;
  flex: 1;
}
.source-info {
  color: #303133;
  font-size: 13px;
  line-height: 21px;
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
.form-error {
  color: #f56c6c;
  font-size: 12px;
  line-height: 20px;
  margin-top: 4px;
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
.muted {
  color: #909399;
  font-size: 13px;
}
.clamp-2 {
  overflow: hidden;
  text-overflow: ellipsis;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}
@media (max-width: 900px) {
  .metric-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
  .question-layout,
  .reuse-layout {
    grid-template-columns: 1fr;
  }
  .question-list {
    max-height: 300px;
  }
}
@media (max-width: 768px) {
  .form-grid {
    grid-template-columns: 1fr;
  }
  .metric-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
