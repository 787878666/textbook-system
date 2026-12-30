<template>
  <div class="admin-cases-page">
    <el-card shadow="never">
      <el-tabs v-model="activeTab" @tab-change="onTabChange">
        <el-tab-pane label="学生需求" name="cases">
          <el-form :inline="true" :model="query" class="filter-form" @submit.prevent>
            <el-form-item label="状态">
              <el-select v-model="query.status" clearable placeholder="全部状态" style="width: 165px" @change="handleSearch">
                <el-option v-for="item in CASE_STATUS_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
              </el-select>
            </el-form-item>
            <el-form-item label="类别">
              <el-select v-model="query.category" clearable placeholder="全部类别" style="width: 160px" @change="handleSearch">
                <el-option v-for="item in CASE_CATEGORIES" :key="item.value" :label="item.label" :value="item.value" />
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
            <el-form-item>
              <el-button type="primary" @click="handleSearch">查询</el-button>
              <el-button @click="handleReset">重置</el-button>
              <el-button :loading="casesLoading" @click="fetchCases">刷新</el-button>
            </el-form-item>
          </el-form>

          <el-alert
            v-if="casesError"
            class="state-alert"
            :type="casesHasData ? 'warning' : 'error'"
            :title="casesHasData ? '需求列表刷新失败，当前显示上次结果' : '需求列表加载失败'"
            :closable="false"
            show-icon
          >
            <div class="alert-body">
              <span>{{ casesErrorMessage }}</span>
              <el-button size="small" type="primary" plain :loading="casesLoading" @click="fetchCases">重试</el-button>
            </div>
          </el-alert>

          <div class="table-wrap">
            <el-table v-loading="casesLoading" :data="cases" border stripe :empty-text="casesEmptyText">
              <el-table-column label="单号 / 时间" width="160">
                <template #default="{ row }">
                  <div class="cell-main">{{ row.caseNo || `#${row.id}` }}</div>
                  <div class="cell-sub">{{ formatDateTime(row.createdAt || row.submitTime) }}</div>
                </template>
              </el-table-column>
              <el-table-column label="学生" width="120">
                <template #default="{ row }">
                  <div>{{ studentNameOf(row) }}</div>
                  <div class="cell-sub">{{ studentUsernameOf(row) }}</div>
                </template>
              </el-table-column>
              <el-table-column label="类别" width="118">
                <template #default="{ row }">
                  <el-tag size="small" effect="plain">{{ row.categoryName || categoryLabel(row.category) }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="需求" min-width="220">
                <template #default="{ row }">
                  <div class="cell-main">{{ row.title }}</div>
                  <div class="cell-sub clamp-2">{{ row.description || '-' }}</div>
                </template>
              </el-table-column>
              <el-table-column label="课程 / 教师" min-width="150">
                <template #default="{ row }">
                  <div>{{ row.courseName || '-' }}</div>
                  <div class="cell-sub">{{ teacherOf(row) }}</div>
                </template>
              </el-table-column>
              <el-table-column label="状态" width="120" align="center">
                <template #default="{ row }">
                  <el-tag :type="caseStatusType(row.status)">{{ row.statusName || caseStatusLabel(row.status) }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="操作" width="150" fixed="right">
                <template #default="{ row }">
                  <el-button type="primary" link @click="openDetail(row)">查看 / 处理</el-button>
                  <el-button
                    v-if="row.status === 'SUBMITTED'"
                    type="success"
                    link
                    :loading="actionSubmitting && actionTargetId === row.id"
                    :disabled="actionSubmitting"
                    @click="acceptCase(row)"
                  >受理</el-button>
                </template>
              </el-table-column>
            </el-table>
          </div>
          <div class="pager">
            <el-pagination
              v-model:current-page="query.page"
              v-model:page-size="query.size"
              background
              layout="total, sizes, prev, pager, next"
              :total="total"
              :page-sizes="[10, 20, 50]"
              @current-change="fetchCases"
              @size-change="handleSizeChange"
            />
          </div>
        </el-tab-pane>

        <el-tab-pane label="教师教材申请" name="teaching">
          <el-form :inline="true" class="filter-form" @submit.prevent>
            <el-form-item label="审核状态">
              <el-select v-model="teachingQuery.status" clearable placeholder="全部状态" style="width: 150px" @change="loadTeaching">
                <el-option label="待审核" :value="0" />
                <el-option label="已通过" :value="1" />
                <el-option label="已驳回" :value="2" />
              </el-select>
            </el-form-item>
            <el-form-item>
              <el-button :loading="textbookLoading || editionLoading" @click="loadTeaching">刷新申请</el-button>
            </el-form-item>
          </el-form>

          <el-tabs v-model="teachingKind" class="inner-tabs">
            <el-tab-pane label="教材新增申请" name="textbook">
              <el-alert
                v-if="textbookError"
                class="state-alert"
                :type="textbookHasData ? 'warning' : 'error'"
                :title="textbookHasData ? '新增申请刷新失败，当前显示上次结果' : '新增申请加载失败'"
                :closable="false"
                show-icon
              >
                <div class="alert-body">
                  <span>{{ errorMessage(textbookError) }}</span>
                  <el-button size="small" type="primary" plain :loading="textbookLoading" @click="loadTextbookRequests">重试</el-button>
                </div>
              </el-alert>
              <div class="table-wrap">
                <el-table v-loading="textbookLoading" :data="textbookRequests" border stripe empty-text="暂无教材新增申请">
                  <el-table-column label="申请教材" min-width="210">
                    <template #default="{ row }">
                      <div class="cell-main">{{ requestTitle(row) }}</div>
                      <div class="cell-sub">{{ requestBookMeta(row) }}</div>
                    </template>
                  </el-table-column>
                  <el-table-column label="课程 / 教师" min-width="150">
                    <template #default="{ row }">
                      <div>{{ row.courseName || courseNameOf(row) }}</div>
                      <div class="cell-sub">{{ teacherOf(row) }}</div>
                    </template>
                  </el-table-column>
                  <el-table-column label="价格" width="92" align="right">
                    <template #default="{ row }">{{ serverAmount(requestPrice(row)) }}</template>
                  </el-table-column>
                  <el-table-column label="申请理由" min-width="180">
                    <template #default="{ row }">
                      <div class="clamp-2">{{ row.reason || row.applyReason || '-' }}</div>
                    </template>
                  </el-table-column>
                  <el-table-column label="状态" width="100" align="center">
                    <template #default="{ row }">
                      <el-tag :type="requestStatusType(row)">{{ requestStatusText(row) }}</el-tag>
                    </template>
                  </el-table-column>
                  <el-table-column label="审核意见" min-width="160">
                    <template #default="{ row }">{{ reviewCommentOf(row) }}</template>
                  </el-table-column>
                  <el-table-column label="提交时间" width="140">
                    <template #default="{ row }">{{ formatDateTime(requestTime(row)) }}</template>
                  </el-table-column>
                  <el-table-column label="操作" width="84" fixed="right">
                    <template #default="{ row }">
                      <el-button v-if="isPendingRequest(row)" type="primary" link @click="openReview(row, 'textbook')">审核</el-button>
                      <span v-else class="muted">-</span>
                    </template>
                  </el-table-column>
                </el-table>
              </div>
            </el-tab-pane>

            <el-tab-pane label="教材换版申请" name="edition">
              <el-alert
                type="info"
                :closable="false"
                show-icon
                class="state-alert"
                title="通过换版保留旧版本及已付订单，仅后续批次使用新版。"
              />
              <el-alert
                v-if="editionError"
                class="state-alert"
                :type="editionHasData ? 'warning' : 'error'"
                :title="editionHasData ? '换版申请刷新失败，当前显示上次结果' : '换版申请加载失败'"
                :closable="false"
                show-icon
              >
                <div class="alert-body">
                  <span>{{ errorMessage(editionError) }}</span>
                  <el-button size="small" type="primary" plain :loading="editionLoading" @click="loadEditionRequests">重试</el-button>
                </div>
              </el-alert>
              <div class="table-wrap">
                <el-table v-loading="editionLoading" :data="editionRequests" border stripe empty-text="暂无教材换版申请">
                  <el-table-column label="原教材" min-width="190">
                    <template #default="{ row }">
                      <div class="cell-main">{{ originalTitle(row) }}</div>
                      <div class="cell-sub">{{ originalMeta(row) }}</div>
                    </template>
                  </el-table-column>
                  <el-table-column label="申请换为新教材" min-width="220">
                    <template #default="{ row }">
                      <div class="cell-main">{{ newTitle(row) }}</div>
                      <div class="cell-sub">{{ newMeta(row) }}</div>
                    </template>
                  </el-table-column>
                  <el-table-column label="课程 / 教师" min-width="145">
                    <template #default="{ row }">
                      <div>{{ row.courseName || courseNameOf(row) }}</div>
                      <div class="cell-sub">{{ teacherOf(row) }}</div>
                    </template>
                  </el-table-column>
                  <el-table-column label="换版原因" min-width="170">
                    <template #default="{ row }"><div class="clamp-2">{{ row.reason || '-' }}</div></template>
                  </el-table-column>
                  <el-table-column label="状态" width="100" align="center">
                    <template #default="{ row }">
                      <el-tag :type="requestStatusType(row)">{{ requestStatusText(row) }}</el-tag>
                    </template>
                  </el-table-column>
                  <el-table-column label="审核意见" min-width="160">
                    <template #default="{ row }">{{ reviewCommentOf(row) }}</template>
                  </el-table-column>
                  <el-table-column label="提交时间" width="140">
                    <template #default="{ row }">{{ formatDateTime(requestTime(row)) }}</template>
                  </el-table-column>
                  <el-table-column label="操作" width="84" fixed="right">
                    <template #default="{ row }">
                      <el-button v-if="isPendingRequest(row)" type="primary" link @click="openReview(row, 'edition')">审核</el-button>
                      <span v-else class="muted">-</span>
                    </template>
                  </el-table-column>
                </el-table>
              </div>
            </el-tab-pane>
          </el-tabs>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <el-drawer v-model="detailVisible" title="需求详情" size="min(860px, 96vw)" destroy-on-close>
      <div v-if="selectedCase" class="detail-body">
        <div class="detail-head">
          <div>
            <div class="detail-title">{{ selectedCase.title }}</div>
            <div class="detail-sub">{{ selectedCase.caseNo || `#${selectedCase.id}` }} · 创建于 {{ formatDateTime(selectedCase.createdAt || selectedCase.submitTime) }}</div>
          </div>
          <el-tag :type="caseStatusType(selectedCase.status)" size="large">{{ selectedCase.statusName || caseStatusLabel(selectedCase.status) }}</el-tag>
        </div>

        <el-descriptions :column="2" border size="small" class="detail-desc">
          <el-descriptions-item label="学生">{{ studentNameOf(selectedCase) }}<span v-if="studentUsernameOf(selectedCase) !== '-'">（{{ studentUsernameOf(selectedCase) }}）</span></el-descriptions-item>
          <el-descriptions-item label="类别">{{ selectedCase.categoryName || categoryLabel(selectedCase.category) }}</el-descriptions-item>
          <el-descriptions-item label="课程">{{ selectedCase.courseName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="教师">{{ teacherOf(selectedCase) }}</el-descriptions-item>
          <el-descriptions-item label="处理人">{{ selectedCase.assigneeName || '-' }}</el-descriptions-item>
          <el-descriptions-item label="最近更新">{{ formatDateTime(selectedCase.updatedAt) }}</el-descriptions-item>
          <el-descriptions-item label="关联上下文">{{ contextSummary(selectedCase) }}</el-descriptions-item>
          <el-descriptions-item label="关闭时间">{{ formatDateTime(selectedCase.closedAt) }}</el-descriptions-item>
        </el-descriptions>

        <section class="detail-section">
          <div class="section-label">需求描述</div>
          <div class="section-text">{{ selectedCase.description || '（未填写）' }}</div>
        </section>
        <section class="detail-section">
          <div class="section-label">处理结果</div>
          <div class="section-text">{{ selectedCase.outcome || '暂无处理结果' }}</div>
        </section>
        <section class="detail-section">
          <div class="section-label">解决说明</div>
          <div class="section-text">{{ selectedCase.resolution || '暂无解决说明' }}</div>
        </section>
        <section v-if="selectedCase.teacherReply" class="detail-section reply-box">
          <div class="section-label">教师答复</div>
          <div class="section-text">{{ selectedCase.teacherReply }}</div>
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

        <section class="detail-section supplement-section">
          <div class="section-head">
            <div class="section-label">增补单</div>
            <el-button type="primary" plain size="small" :disabled="!canCreateSupplement" @click="openSupplement(selectedCase)">创建增补单</el-button>
          </div>
          <div class="supplement-tip">增补单独立于原批次与采购单，学生可见并可在站内通知中追踪。</div>
          <el-alert v-if="supplementsError" class="state-alert" type="warning" :closable="false" show-icon title="增补单加载失败">
            <div class="alert-body">
              <span>{{ errorMessage(supplementsError) }}</span>
              <el-button size="small" type="primary" plain :loading="supplementsLoading" @click="loadCaseSupplements(selectedCase)">重试</el-button>
            </div>
          </el-alert>
          <div v-loading="supplementsLoading">
            <div v-if="selectedSupplements.length" class="supplement-list">
              <article v-for="supp in selectedSupplements" :key="supp.id ?? supp.supplementNo" class="supplement-card">
                <div class="supplement-main">
                  <div class="supplement-no">{{ supp.supplementNo || `增补单 #${supp.id}` }}</div>
                  <div class="supplement-meta">
                    {{ supp.bookTypeName || bookTypeLabel(supp.bookType) }} · 应付 {{ serverAmount(supp.payAmount ?? supp.amountDue) }}
                    · 截止 {{ formatDateTime(supp.expiresAt || supp.deadline) }}
                  </div>
                  <div v-if="supp.remark || supp.reason" class="cell-sub">备注：{{ supp.remark || supp.reason }}</div>
                </div>
                <div class="supplement-right">
                  <el-tag :type="supplementStatusType(supp)">{{ supplementStatusText(supp) }}</el-tag>
                  <el-button
                    v-if="canDeliverSupplement(supp)"
                    type="success"
                    size="small"
                    :loading="supplementDeliveringId === supp.id"
                    :disabled="supplementDeliveringId != null"
                    @click="deliverSupplement(supp)"
                  >登记发放</el-button>
                </div>
              </article>
            </div>
            <div v-else-if="!supplementsLoading && !supplementsError" class="no-supplement">暂无增补单</div>
          </div>
        </section>

        <section v-if="isActiveCase" class="action-panel">
          <div class="section-label">处理操作</div>
          <div class="action-buttons">
            <el-button
              v-if="selectedCase.status === 'SUBMITTED'"
              type="success"
              :loading="actionSubmitting && actionTargetId === selectedCase.id"
              :disabled="actionSubmitting"
              @click="acceptCase(selectedCase)"
            >受理</el-button>
            <el-button
              v-if="canDo('need-info')"
              type="warning"
              plain
              :disabled="actionSubmitting"
              @click="openAction(selectedCase, 'need-info')"
            >退回补资料</el-button>
            <el-button
              v-if="canDo('reject')"
              type="danger"
              plain
              :disabled="actionSubmitting"
              @click="openAction(selectedCase, 'reject')"
            >驳回</el-button>
            <el-button
              v-if="canDo('resolve')"
              type="primary"
              :disabled="actionSubmitting"
              @click="openAction(selectedCase, 'resolve')"
            >处理完成</el-button>
          </div>
        </section>
        <div v-if="canCreateSupplement && !isActiveCase" class="action-panel">
          <div class="action-buttons">
            <el-button type="primary" plain @click="openSupplement(selectedCase)">创建增补单</el-button>
          </div>
        </div>
      </div>
      <template #footer>
        <el-button @click="detailVisible = false">关闭</el-button>
      </template>
    </el-drawer>

    <el-dialog v-model="actionVisible" :title="actionTitle" width="580px" :close-on-click-modal="false" destroy-on-close>
      <el-alert
        v-if="actionTarget"
        class="state-alert"
        type="info"
        :closable="false"
        show-icon
        :title="`${actionTarget.caseNo || '#' + actionTarget.id} · ${actionTarget.title}`"
      />
      <el-form label-width="92px" @submit.prevent>
        <el-form-item :label="actionNoteLabel" required>
          <el-input
            v-model="actionForm.note"
            type="textarea"
            :rows="5"
            maxlength="1000"
            show-word-limit
            :placeholder="actionPlaceholder"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="actionSubmitting" @click="actionVisible = false">取消</el-button>
        <el-button :type="actionButtonType" :loading="actionSubmitting" @click="submitAction">确认{{ actionTitle }}</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="supplementVisible" title="创建增补单" width="600px" :close-on-click-modal="false" destroy-on-close>
      <el-alert
        v-if="supplementTarget"
        class="state-alert"
        type="info"
        :closable="false"
        show-icon
        :title="`${supplementTarget.caseNo || '#' + supplementTarget.id} · ${supplementTarget.courseName || '未关联课程'} · ${supplementTarget.title}`"
        description="增补单不会修改原批次或采购单；创建后学生可见，并可在站内通知追踪。"
      />
      <el-form label-width="96px" @submit.prevent>
        <el-form-item label="增补教材" required>
          <el-select v-model="supplementForm.selectionId" :loading="loadingBooks" style="width:100%"
            placeholder="请选择本次补订的教材与版次" :disabled="supplementSubmitting">
            <el-option v-for="book in bookOptions" :key="book.selectionId" :value="book.selectionId"
              :label="[book.title, book.edition, book.isbn].filter(Boolean).join(' · ')" />
          </el-select>
          <div v-if="!loadingBooks && !bookOptions.length" class="cell-sub">暂无可选教材，请确认课程已有有效申报后重试。</div>
        </el-form-item>
        <el-form-item label="教材类型" required>
          <el-radio-group v-model="supplementForm.bookType">
            <el-radio :value="1">新书</el-radio>
            <el-radio :value="2">旧书</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="selectedBook" label="学生应付">
          <strong>{{ serverAmount(confirmedPrice) }}</strong>
          <span class="cell-sub">　ISBN {{ selectedBook.isbn }} · {{ selectedBook.edition || '版次未填写' }}</span>
        </el-form-item>
        <el-form-item label="缴费截止" required>
          <el-date-picker
            v-model="supplementForm.deadline"
            type="datetime"
            value-format="YYYY-MM-DDTHH:mm:ss"
            format="YYYY-MM-DD HH:mm:ss"
            placeholder="选择截止时间"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="supplementForm.remark" type="textarea" :rows="3" maxlength="255" show-word-limit placeholder="选填，将展示给学生" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="supplementSubmitting" @click="supplementVisible = false">取消</el-button>
        <el-button type="primary" :loading="supplementSubmitting" :disabled="loadingBooks || !selectedBook || confirmedPrice == null" @click="submitSupplement">创建增补单</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="reviewVisible" :title="reviewForm.kind === 'edition' ? '审核教材换版申请' : '审核教材新增申请'" width="580px" :close-on-click-modal="false" destroy-on-close>
      <el-alert
        v-if="reviewForm.kind === 'edition'"
        class="state-alert"
        type="info"
        :closable="false"
        show-icon
        title="通过换版保留旧版本及已付订单，仅后续批次使用新版。"
      />
      <el-alert
        v-if="reviewForm.row"
        class="state-alert"
        type="info"
        :closable="false"
        show-icon
        :title="reviewForm.kind === 'edition' ? `${originalTitle(reviewForm.row)} → ${newTitle(reviewForm.row)}` : requestTitle(reviewForm.row)"
      />
      <el-form label-width="90px" @submit.prevent>
        <el-form-item label="审核结果" required>
          <el-radio-group v-model="reviewForm.result">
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
            :placeholder="reviewForm.result === 2 ? '驳回时必须填写原因' : '选填审核意见'"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="reviewSubmitting" @click="reviewVisible = false">取消</el-button>
        <el-button :type="reviewForm.result === 1 ? 'success' : 'danger'" :loading="reviewSubmitting" @click="submitReview">
          {{ reviewForm.result === 1 ? '确认通过' : '确认驳回' }}
        </el-button>
      </template>
    </el-dialog>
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
  CASE_STATUS_OPTIONS,
  canSupplementCase,
  extractList,
  formatDateTime,
  isPendingRequest,
  serverAmount,
  supplementPrice,
  bookTypeLabel
} from '@/utils/phase2'

const route = useRoute()
const activeTab = ref(route.query.tab === 'teaching' ? 'teaching' : 'cases')
const teachingKind = ref('textbook')

// ---------- 学生需求 ----------
const query = reactive({ status: '', category: '', semester: '', page: 1, size: 10 })
const cases = ref([])
const total = ref(0)
const casesLoading = ref(false)
const casesHasData = ref(false)
const casesError = ref(null)
const casesErrorMessage = computed(() => errorText(casesError.value) || '请稍后重试')
const casesEmptyText = computed(() => {
  if (casesError.value && casesHasData.value) return '上次成功加载时暂无符合条件的需求'
  if (casesError.value) return '需求列表加载失败，请点击重试'
  return '暂无学生需求'
})

function categoryLabel(value) {
  return CASE_CATEGORY_LABELS[value] || value || '-'
}

function caseStatusLabel(value) {
  return CASE_STATUS_LABELS[value] || value || '-'
}

function caseStatusType(status) {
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

function studentNameOf(row) {
  return row?.studentName || row?.student?.realName || row?.studentRealName || row?.realName || '-'
}

function studentUsernameOf(row) {
  return row?.studentUsername || row?.studentNo || row?.student?.username || row?.username || '-'
}

function teacherOf(row) {
  return row?.teacherName || row?.teacher?.realName || row?.assigneeName || row?.teacherUsername || '-'
}

function contextSummary(row) {
  if (!row?.contextType && row?.contextId == null) return '未关联'
  const type = { COURSE: '课程', ORDER_ITEM: '购书明细', STUDENT_TEXTBOOK: '已选记录' }[row.contextType] || row.contextType || '关联对象'
  return `${type} #${row.contextId ?? '-'}`
}

const selectedCaseId = ref(null)
const selectedCase = ref(null)
const selectedEvents = computed(() => Array.isArray(selectedCase.value?.events) ? selectedCase.value.events : [])
const detailVisible = ref(false)

function syncSelectedCase() {
  if (selectedCaseId.value == null) return
  const found = cases.value.find(item => String(item.id) === String(selectedCaseId.value))
  if (found) selectedCase.value = found
}

async function fetchCases() {
  if (casesLoading.value) return
  casesLoading.value = true
  try {
    const data = await request.get('/admin/cases', {
      params: {
        status: query.status || undefined,
        category: query.category || undefined,
        semester: query.semester?.trim() || undefined,
        page: query.page,
        size: query.size
      }
    })
    cases.value = extractList(data)
    total.value = Number(data?.total) || cases.value.length
    casesHasData.value = true
    casesError.value = null
    syncSelectedCase()
  } catch (err) {
    casesError.value = err || new Error('加载学生需求失败')
  } finally {
    casesLoading.value = false
  }
}

function handleSearch() {
  query.page = 1
  fetchCases()
}

function handleReset() {
  query.status = ''
  query.category = ''
  query.semester = ''
  query.page = 1
  fetchCases()
}

function handleSizeChange() {
  query.page = 1
  fetchCases()
}

async function reloadSelectedData() {
  await fetchCases()
  if (detailVisible.value && selectedCase.value) {
    await loadCaseSupplements(selectedCase.value)
  }
}

function openDetail(row) {
  selectedCaseId.value = row?.id ?? null
  selectedCase.value = row || null
  selectedSupplements.value = []
  supplementsError.value = null
  detailVisible.value = true
  loadCaseSupplements(row)
}

// ---------- 处理动作 ----------
const actionSubmitting = ref(false)
const actionTargetId = ref(null)
const actionVisible = ref(false)
const actionType = ref('')
const actionTarget = ref(null)
const actionForm = reactive({ note: '' })

const isActiveCase = computed(() => ['SUBMITTED', 'ACCEPTED', 'NEED_INFO'].includes(selectedCase.value?.status))
function canDo(type) {
  const status = selectedCase.value?.status
  if (type === 'resolve') return ['ACCEPTED', 'NEED_INFO'].includes(status)
  if (type === 'need-info' || type === 'reject') return ['SUBMITTED', 'ACCEPTED', 'NEED_INFO'].includes(status)
  return false
}

const actionTitle = computed(() => ({
  'need-info': '退回补充资料',
  reject: '驳回需求',
  resolve: '处理完成'
}[actionType.value] || '处理需求'))
const actionNoteLabel = computed(() => ({
  'need-info': '需补充内容',
  reject: '驳回原因',
  resolve: '处理结果说明'
}[actionType.value] || '处理说明'))
const actionPlaceholder = computed(() => ({
  'need-info': '请说明学生需要补充的资料或信息',
  reject: '请说明驳回原因，学生可见',
  resolve: '请说明处理结果与解决方式，学生确认后关闭'
}[actionType.value] || '请填写处理说明'))
const actionButtonType = computed(() => ({ 'need-info': 'warning', reject: 'danger', resolve: 'primary' }[actionType.value] || 'primary'))

async function acceptCase(row) {
  if (!row || actionSubmitting.value) return
  try {
    await ElMessageBox.confirm(`确定受理「${row.title}」吗？`, '受理需求', {
      confirmButtonText: '确认受理', cancelButtonText: '取消', type: 'info'
    })
  } catch {
    return
  }
  actionSubmitting.value = true
  actionTargetId.value = row.id
  try {
    await request.post(`/admin/cases/${row.id}/accept`)
    ElMessage.success('需求已受理')
    await reloadSelectedData()
  } catch {
    // 请求拦截器已提示错误
  } finally {
    actionSubmitting.value = false
    actionTargetId.value = null
  }
}

function openAction(row, type) {
  if (!row || !['need-info', 'reject', 'resolve'].includes(type)) return
  actionType.value = type
  actionTarget.value = row
  actionForm.note = ''
  actionVisible.value = true
}

async function submitAction() {
  if (actionSubmitting.value || !actionTarget.value || !actionType.value) return
  const note = actionForm.note.trim()
  if (!note) {
    ElMessage.warning(actionType.value === 'reject' ? '驳回时必须填写原因' : '请填写处理说明')
    return
  }
  actionSubmitting.value = true
  actionTargetId.value = actionTarget.value.id
  try {
    await request.post(`/admin/cases/${actionTarget.value.id}/${actionType.value}`, { note })
    ElMessage.success(actionType.value === 'resolve' ? '已标记处理完成，等待学生确认' : actionType.value === 'reject' ? '需求已驳回' : '已退回学生补充资料')
    actionVisible.value = false
    await reloadSelectedData()
  } catch {
    // 请求拦截器已提示错误，保留填写内容
  } finally {
    actionSubmitting.value = false
    actionTargetId.value = null
  }
}

// ---------- 增补单 ----------
const supplementsLoading = ref(false)
const supplementsError = ref(null)
const selectedSupplements = ref([])
const supplementDeliveringId = ref(null)
const supplementVisible = ref(false)
const supplementSubmitting = ref(false)
const supplementTarget = ref(null)
const supplementForm = reactive({ selectionId: null, bookType: 1, deadline: '', remark: '' })
const bookOptions = ref([])
const loadingBooks = ref(false)
const selectedBook = computed(() => bookOptions.value.find(book => book.selectionId === supplementForm.selectionId))
const confirmedPrice = computed(() => supplementPrice(selectedBook.value, supplementForm.bookType))
let bookQuery = 0

const canCreateSupplement = computed(() => {
  const row = selectedCase.value
  if (!row || !canSupplementCase(row)) return false
  if (row.supplementId != null || row.supplementNo) return false
  const open = selectedSupplements.value.some((supp) => {
    const status = String(supp?.status || '').toUpperCase()
    return !['CANCELLED', 'EXPIRED', 'REFUNDED', 'COMPLETED'].includes(status)
  })
  return !open
})

const SUPPLEMENT_STATUS_LABELS = {
  PENDING_PAYMENT: '待付款',
  PAID: '已付款',
  TO_PURCHASE: '待采购',
  ORDERED: '已采购',
  READY: '可领取',
  COMPLETED: '已完成',
  CANCELLED: '已取消',
  EXPIRED: '已过期',
  REFUNDED: '已退款'
}

function supplementStatusText(supp) {
  return supp?.statusName || SUPPLEMENT_STATUS_LABELS[supp?.status] || supp?.status || '已创建'
}

function supplementStatusType(supp) {
  const status = String(supp?.status || '').toUpperCase()
  if (['CANCELLED', 'EXPIRED', 'REFUNDED'].includes(status)) return 'info'
  if (status === 'COMPLETED') return 'success'
  if (status === 'READY') return 'success'
  if (['PAID', 'TO_PURCHASE', 'ORDERED'].includes(status)) return 'primary'
  const text = `${supp?.status || ''} ${supp?.statusName || ''}`.toUpperCase()
  if (text.includes('CANCEL') || text.includes('取消') || text.includes('CLOSE') || text.includes('关闭')) return 'info'
  if (text.includes('RECEIV') || text.includes('DELIVER') || text.includes('已领') || text.includes('已发') || text.includes('完成')) return 'success'
  if (text.includes('PAID') || text.includes('已付') || text.includes('待发') || text.includes('待领')) return 'primary'
  return 'warning'
}

function canDeliverSupplement(supp) {
  if (!supp || supp.id == null) return false
  if (supp.delivered === true || supp.deliverStatus === 1 || supp.deliveredAt) return false
  return String(supp.status || '').toUpperCase() === 'READY' && Number(supp.payStatus) === 1
}

async function loadCaseSupplements(row) {
  if (!row) return
  supplementsLoading.value = true
  supplementsError.value = null
  try {
    const data = await request.get('/admin/supplements')
    const all = extractList(data)
    selectedSupplements.value = all.filter((supp) => {
      if (!supp) return false
      const caseId = supp.caseId ?? supp.demandId ?? supp.sourceCaseId ?? supp.case?.id
      if (caseId != null && String(caseId) === String(row.id)) return true
      if (row.supplementId != null && String(supp.id) === String(row.supplementId)) return true
      return Boolean(row.supplementNo && supp.supplementNo === row.supplementNo)
    })
  } catch (err) {
    supplementsError.value = err || new Error('加载增补单失败')
  } finally {
    supplementsLoading.value = false
  }
}

async function openSupplement(row) {
  if (!row) return
  const current = ++bookQuery
  bookOptions.value = []
  loadingBooks.value = true
  supplementForm.selectionId = null
  supplementTarget.value = row
  supplementForm.bookType = 1
  supplementForm.deadline = ''
  supplementForm.remark = ''
  supplementVisible.value = true
  try {
    const choices = await request.get(`/admin/cases/${row.id}/supplement/options`)
    if (current !== bookQuery) return
    bookOptions.value = extractList(choices)
    if (bookOptions.value.length === 1) supplementForm.selectionId = bookOptions.value[0].selectionId
  } catch {
    if (current === bookQuery) supplementVisible.value = false
  } finally {
    if (current === bookQuery) loadingBooks.value = false
  }
}

async function submitSupplement() {
  if (supplementSubmitting.value || !supplementTarget.value) return
  if (!selectedBook.value || confirmedPrice.value == null) return ElMessage.warning('请核对增补教材和报价')
  if (![1, 2].includes(Number(supplementForm.bookType))) {
    ElMessage.warning('请选择教材类型')
    return
  }
  if (!supplementForm.deadline) {
    ElMessage.warning('请选择缴费截止时间')
    return
  }
  const body = {
    selectionId: selectedBook.value.selectionId,
    expectedPrice: confirmedPrice.value,
    bookType: Number(supplementForm.bookType),
    deadline: supplementForm.deadline,
    remark: supplementForm.remark.trim() || null
  }
  supplementSubmitting.value = true
  try {
    const res = await request.post(`/admin/cases/${supplementTarget.value.id}/supplement`, body)
    ElMessage.success(`增补单${res?.supplementNo ? ` ${res.supplementNo}` : ''}已创建，学生应付 ${serverAmount(res?.payAmount)}`)
    supplementVisible.value = false
    if (selectedCase.value && String(selectedCase.value.id) === String(supplementTarget.value.id)) {
      selectedSupplements.value = [
        {
          id: res?.id,
          supplementNo: res?.supplementNo,
          caseId: supplementTarget.value.id,
          bookType: body.bookType,
          payAmount: res?.payAmount,
          deadline: body.deadline,
          remark: body.remark,
          statusName: '待学生处理'
        },
        ...selectedSupplements.value
      ]
    }
    await reloadSelectedData()
  } catch {
    // 请求拦截器已提示错误，保留填写内容
  } finally {
    supplementSubmitting.value = false
  }
}

async function deliverSupplement(supp) {
  if (!supp || supp.id == null || supplementDeliveringId.value != null) return
  try {
    await ElMessageBox.confirm(`确认登记发放增补单 ${supp.supplementNo || '#' + supp.id} 吗？`, '登记发放', {
      confirmButtonText: '确认发放', cancelButtonText: '取消', type: 'warning'
    })
  } catch {
    return
  }
  supplementDeliveringId.value = supp.id
  try {
    await request.post(`/admin/supplements/${supp.id}/deliver`)
    ElMessage.success('增补单已登记发放')
    await loadCaseSupplements(selectedCase.value)
  } catch {
    // 请求拦截器已提示错误
  } finally {
    supplementDeliveringId.value = null
  }
}

// ---------- 教师申请 ----------
const teachingQuery = reactive({ status: '' })
const textbookRequests = ref([])
const editionRequests = ref([])
const textbookLoading = ref(false)
const editionLoading = ref(false)
const textbookHasData = ref(false)
const editionHasData = ref(false)
const textbookError = ref(null)
const editionError = ref(null)
const teachingLoaded = ref(false)

function errorMessage(err) {
  return errorText(err) || '请稍后重试'
}

async function loadTextbookRequests() {
  textbookLoading.value = true
  try {
    const data = await request.get('/admin/teaching/textbook-requests', {
      params: { status: teachingQuery.status === '' ? undefined : teachingQuery.status }
    })
    textbookRequests.value = extractList(data)
    textbookHasData.value = true
    textbookError.value = null
  } catch (err) {
    textbookError.value = err || new Error('加载教材新增申请失败')
  } finally {
    textbookLoading.value = false
  }
}

async function loadEditionRequests() {
  editionLoading.value = true
  try {
    const data = await request.get('/admin/teaching/edition-requests', {
      params: { status: teachingQuery.status === '' ? undefined : teachingQuery.status }
    })
    editionRequests.value = extractList(data)
    editionHasData.value = true
    editionError.value = null
  } catch (err) {
    editionError.value = err || new Error('加载教材换版申请失败')
  } finally {
    editionLoading.value = false
  }
}

async function loadTeaching() {
  teachingLoaded.value = true
  await Promise.all([loadTextbookRequests(), loadEditionRequests()])
}

function onTabChange(name) {
  if (name === 'teaching' && !teachingLoaded.value) loadTeaching()
  else if (name === 'cases' && !casesHasData.value) fetchCases()
}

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

function requestStatusText(row) {
  if (row?.statusName) return row.statusName
  if (isPendingRequest(row)) return '待审核'
  const status = row?.status
  if (status === 1 || status === '1' || ['APPROVED', 'PASSED', 'PASS'].includes(String(status).toUpperCase())) return '已通过'
  if (status === 2 || status === '2' || ['REJECTED', 'REJECT'].includes(String(status).toUpperCase())) return '已驳回'
  return status ?? '-'
}

function requestStatusType(row) {
  if (isPendingRequest(row)) return 'warning'
  const text = `${requestStatusText(row)} ${row?.status || ''}`.toUpperCase()
  if (text.includes('通过') || text.includes('APPROV') || text.includes('PASS') || row?.status === 1) return 'success'
  if (text.includes('驳回') || text.includes('REJECT') || row?.status === 2) return 'danger'
  return 'info'
}

function reviewCommentOf(row) {
  return row?.reviewComment || row?.latestReviewComment || row?.comment || row?.reviewOpinion || row?.auditComment || '-'
}

function originalTitle(row) {
  return row?.oldTitle || row?.oldTextbookTitle || row?.originalTextbookTitle || row?.currentTextbookTitle || row?.textbookTitle || row?.selection?.textbookTitle || '-'
}

function originalMeta(row) {
  const parts = [
    row?.oldIsbn || row?.originalIsbn || row?.textbookIsbn || row?.isbn,
    row?.oldEdition || row?.originalEdition || row?.textbookEdition || row?.edition,
    row?.oldPublisher || row?.originalPublisher || row?.publisher
  ].filter(Boolean)
  return parts.length ? parts.join(' · ') : '-'
}

function newTitle(row) {
  return row?.newTextbookTitle || row?.targetTextbookTitle || row?.newTitle || row?.proposedTextbookTitle || row?.newBookTitle || row?.textbook?.title || '-'
}

function newMeta(row) {
  const parts = [
    row?.newIsbn || row?.targetIsbn || row?.newTextbookIsbn || row?.newBookIsbn,
    row?.newEdition || row?.targetEdition || row?.newTextbookEdition,
    row?.newPublisher || row?.targetPublisher || row?.newTextbookPublisher,
    row?.newPrice ?? row?.price
  ].filter(value => value !== undefined && value !== null && value !== '')
  return parts.length ? parts.map((value, index) => index === parts.length - 1 && /^\d+(?:\.\d+)?$/.test(String(value)) && parts.length === 4 ? serverAmount(value) : value).join(' · ') : '-'
}

// ---------- 审核 ----------
const reviewVisible = ref(false)
const reviewSubmitting = ref(false)
const reviewForm = reactive({ kind: 'textbook', row: null, result: 1, comment: '' })

function openReview(row, kind) {
  reviewForm.kind = kind
  reviewForm.row = row
  reviewForm.result = 1
  reviewForm.comment = ''
  reviewVisible.value = true
}

async function submitReview() {
  if (reviewSubmitting.value || !reviewForm.row) return
  if (reviewForm.result === 2 && !reviewForm.comment.trim()) {
    ElMessage.warning('驳回时必须填写原因')
    return
  }
  reviewSubmitting.value = true
  const url = reviewForm.kind === 'textbook'
    ? `/admin/teaching/textbook-requests/${reviewForm.row.id}/review`
    : `/admin/teaching/edition-requests/${reviewForm.row.id}/review`
  try {
    await request.post(url, { result: Number(reviewForm.result), comment: reviewForm.comment.trim() })
    ElMessage.success(reviewForm.result === 1 ? '申请已通过' : '申请已驳回')
    reviewVisible.value = false
    await loadTeaching()
  } catch {
    // 请求拦截器已提示错误，保留填写内容
  } finally {
    reviewSubmitting.value = false
  }
}

onMounted(() => {
  fetchCases()
  if (activeTab.value === 'teaching') loadTeaching()
})
</script>

<style scoped>
.admin-cases-page {
  max-width: 1320px;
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
.clamp-2 {
  overflow: hidden;
  text-overflow: ellipsis;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}
.pager {
  margin-top: 14px;
  display: flex;
  justify-content: flex-end;
}
.inner-tabs {
  margin-top: 4px;
}
.muted {
  color: #909399;
}
.detail-body {
  padding-bottom: 14px;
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
  margin-bottom: 15px;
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
.section-text.muted {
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
.supplement-section {
  padding: 12px;
  background: #fafcff;
  border: 1px solid #e4edf7;
  border-radius: 8px;
}
.section-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.supplement-tip {
  color: #909399;
  font-size: 12px;
  line-height: 19px;
  margin-bottom: 10px;
}
.supplement-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.supplement-card {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 10px;
  flex-wrap: wrap;
  background: #ffffff;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  padding: 10px 12px;
}
.supplement-main {
  min-width: 0;
  flex: 1;
}
.supplement-no {
  color: #303133;
  font-weight: 600;
  line-height: 22px;
}
.supplement-meta {
  color: #606266;
  font-size: 13px;
  line-height: 21px;
}
.supplement-right {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.no-supplement {
  color: #909399;
  font-size: 13px;
  padding: 4px 0;
}
.action-panel {
  margin-top: 16px;
  padding: 12px 14px;
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  background: #fafcff;
}
.action-buttons {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
.action-buttons .el-button + .el-button {
  margin-left: 0;
}
@media (max-width: 768px) {
  .detail-head {
    flex-direction: column;
  }
  .pager {
    justify-content: flex-start;
    overflow-x: auto;
  }
}
</style>
