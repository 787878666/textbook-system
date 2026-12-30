<template>
  <div class="purchase-page">
    <el-card shadow="never" class="block hero-card">
      <div class="hero-top">
        <div>
          <h2>按学期选购教材</h2>
          <p class="hero-tip">选书、缴费与领书预约均以教务实时数据为准；已付款记录仅展示履约进度。</p>
        </div>
        <div class="semester-tools">
          <el-button type="primary" plain @click="router.push('/student/market?tab=shelf')">已领与自购书架</el-button>
          <el-input
            v-model="semesterQuery"
            clearable
            placeholder="学期（留空为当前）"
            style="width: 190px"
            @keyup.enter="reloadOverview"
            @clear="reloadOverview"
          />
          <el-button type="primary" plain :loading="overviewLoading" @click="reloadOverview">查询</el-button>
          <el-button :loading="overviewLoading || ordersLoading" @click="reloadAll">刷新</el-button>
        </div>
      </div>
      <div v-if="overviewHasData" class="summary-grid">
        <div class="summary-item summary-main">
          <span class="summary-label">本学期购书进度</span>
          <strong>本学期 {{ summaryView.courseCount }} 门课，{{ summaryView.confirmedCourses }} 门已确认，{{ summaryView.pendingCourses }} 门待选</strong>
        </div>
        <div class="summary-item">
          <span class="summary-label">当前学期</span>
          <strong>{{ summaryView.semester }}</strong>
        </div>
        <div class="summary-item">
          <span class="summary-label">最近截止时间</span>
          <strong>{{ summaryView.nearestDeadline }}</strong>
        </div>
      </div>
    </el-card>

    <el-alert
      v-if="overviewAlert"
      class="state-alert"
      :type="overviewAlert.type"
      :title="overviewAlert.title"
      :closable="false"
      show-icon
    >
      <div class="alert-body">
        <span>{{ overviewAlert.message }}</span>
        <el-button size="small" type="primary" plain :loading="overviewLoading" @click="reloadOverview">重试加载购书信息</el-button>
      </div>
    </el-alert>

    <div v-if="overviewLoading && !overviewHasData" v-loading="true" class="loading-box">正在加载购书信息…</div>

    <template v-else-if="overviewHasData">
      <el-empty v-if="!cards.length" description="当前学期暂无需选购的教材" :image-size="88" class="block empty-card" />
      <div v-else class="course-groups">
        <el-card v-for="group in courseGroups" :key="group.key" shadow="never" class="block course-group">
          <template #header>
            <div class="group-head">
              <div class="group-title-wrap">
                <span class="group-title">{{ group.courseName }}</span>
                <span class="group-code">{{ group.courseCode }}</span>
                <span class="group-teacher">教师：{{ group.teacherName }}</span>
              </div>
              <span class="group-count">{{ group.cards.length }} 本教材</span>
            </div>
          </template>
          <div class="book-grid">
            <article
              v-for="card in group.cards"
              :key="card.orderItemId ?? `${group.key}-${card.selectionId}-${card.textbookId}`"
              class="book-card"
            >
              <div class="book-top">
                <div class="book-cover" :style="{ backgroundColor: coverColor(card.title) }">{{ coverChar(card.title) }}</div>
                <div class="book-main">
                  <div class="book-title">{{ card.title || '未命名教材' }}</div>
                  <div class="book-meta">{{ card.author || '作者未提供' }} · {{ card.publisher || '出版社未提供' }}</div>
                  <div class="book-meta">版次：{{ card.edition || '-' }} · ISBN：{{ card.isbn || '-' }}</div>
                  <div class="book-meta">最晚用书日：{{ card.latestUseDate || '-' }}</div>
                </div>
                <el-tag :type="choiceTagType(card.choiceState)" class="state-tag">{{ choiceStateLabel(card.choiceState) }}</el-tag>
              </div>

              <div class="price-row">
                <div class="price-item">
                  <span>新书价</span>
                  <strong>{{ serverAmount(card.newPrice) }}</strong>
                </div>
                <div class="price-item">
                  <span>旧书价</span>
                  <strong>{{ serverAmount(card.oldPrice) }}</strong>
                </div>
                <div class="price-item">
                  <span>{{ Number(card.payStatus) === 1 ? '已付金额' : '待付金额' }}</span>
                  <strong>{{ serverAmount(card.amountDue) }}</strong>
                </div>
              </div>

              <div class="stock-row">
                <el-tag size="small" :type="hasNoOldSeat(card) ? 'danger' : 'warning'" effect="plain">
                  旧书余量：{{ card.oldRemain ?? '-' }} 本（可用库存 {{ card.oldAvailable ?? '-' }}）
                </el-tag>
                <el-tag size="small" :type="rawNumber(card.newRemain) === 0 ? 'danger' : 'primary'" effect="plain">
                  新书可确认：{{ card.newRemain ?? '-' }} 本（可用库存 {{ card.newAvailable ?? '-' }}）
                </el-tag>
                <el-tag v-if="rawNumber(card.shortageQty) > 0" size="small" type="danger">采购缺口 {{ card.shortageQty }} 本</el-tag>
              </div>

              <div class="progress-row">
                <div class="progress-text">
                  <el-tag :type="canActOn(card) ? 'primary' : 'info'" effect="plain">{{ describeCardProgress(card) }}</el-tag>
                  <span v-if="card.holdExpiresAt && canActOn(card)" class="deadline">旧书保留至 {{ formatDateTime(card.holdExpiresAt) }}</span>
                  <span v-if="card.deadline" class="deadline">缴费截止：{{ formatDateTime(card.deadline) }}</span>
                </div>
                <span v-if="Number(card.payStatus) === 1 && !card.afterSaleStatus" class="paid-note">已付款，按所选书种发放</span>
              </div>

              <div class="card-actions">
                <template v-if="canActOn(card)">
                  <el-tag v-if="card.choiceState === 'NOT_SELECTED' && allSeatsTaken(card)" type="info">名额已满</el-tag>
                  <template v-else-if="card.choiceState === 'NOT_SELECTED'">
                    <el-button
                      type="primary"
                      :loading="actingKey === actionKey(card, 'new')"
                      :disabled="actionsDisabled || !canChooseNew(card)"
                      @click="chooseBook(card, 1)"
                    >选新书</el-button>
                    <el-tag v-if="!canChooseNew(card)" size="small" type="danger" effect="plain">新书已满</el-tag>
                    <el-button
                      v-if="!hasNoOldSeat(card) || card.flowMode === 0"
                      type="warning"
                      :loading="actingKey === actionKey(card, 'old')"
                      :disabled="actionsDisabled || hasNoOldSeat(card)"
                      @click="chooseBook(card, 2)"
                    >选旧书</el-button>
                    <el-button
                      v-else
                      type="warning"
                      plain
                      :loading="actingKey === actionKey(card, 'waitlist')"
                      :disabled="actionsDisabled"
                      @click="joinWaitlist(card)"
                    >候补旧书</el-button>
                    <el-button v-if="card.flowMode === 1" :loading="actingKey === actionKey(card, 'self')" :disabled="actionsDisabled" @click="selfBook(card)">我已自备</el-button>
                  </template>

                  <template v-else-if="card.choiceState === 'WAITLIST'">
                    <el-tag type="warning">旧书候补中</el-tag>
                    <el-button
                      type="primary"
                      :loading="actingKey === actionKey(card, 'new')"
                      :disabled="actionsDisabled || !canChooseNew(card)"
                      @click="chooseBook(card, 1)"
                    >选新书</el-button>
                    <el-button
                      type="warning"
                      plain
                      :loading="actingKey === actionKey(card, 'cancelWait')"
                      :disabled="actionsDisabled || !card.waitlistId"
                      @click="cancelWaitlist(card)"
                    >取消候补</el-button>
                  </template>

                  <template v-else-if="card.choiceState === 'SELECTED'">
                    <template v-if="Number(card.payStatus) === 0">
                      <el-button
                        v-if="Number(card.bookType) !== 1"
                        type="primary"
                        :loading="actingKey === actionKey(card, 'changeNew')"
                        :disabled="actionsDisabled || !card.recordId || !canChooseNew(card)"
                        @click="changeType(card, 1)"
                      >改选新书</el-button>
                      <el-button
                        v-if="Number(card.bookType) !== 2"
                        type="warning"
                        :loading="actingKey === actionKey(card, 'changeOld')"
                        :disabled="actionsDisabled || !card.recordId || (card.flowMode === 0 && hasNoOldSeat(card))"
                        @click="changeType(card, 2)"
                      >{{ card.flowMode === 1 && hasNoOldSeat(card) ? '候补旧书' : '改选旧书' }}</el-button>
                      <el-button
                        type="danger"
                        link
                        :loading="actingKey === actionKey(card, 'cancelSelect')"
                        :disabled="actionsDisabled || !card.recordId"
                        @click="cancelSelection(card)"
                      >取消选书</el-button>
                      <el-button
                        v-if="card.flowMode === 1"
                        :loading="actingKey === actionKey(card, 'self')"
                        :disabled="actionsDisabled"
                        @click="selfBook(card)"
                      >我已自备</el-button>
                    </template>
                    <span v-else class="muted-tip">已付款，不能改选、取消或自备</span>
                  </template>

                  <template v-else-if="card.choiceState === 'SELF'">
                    <el-button
                      type="primary"
                      plain
                      :loading="actingKey === actionKey(card, 'withdrawSelf')"
                      :disabled="actionsDisabled"
                      @click="withdrawSelf(card)"
                    >撤回自备</el-button>
                  </template>
                  <span v-else class="muted-tip">当前状态暂无可办理操作</span>
                </template>
                <span v-else-if="isClosedUnpaid(card)" class="readonly-tip">已截止，未缴费</span>
                <span v-else class="readonly-tip">当前不可操作，请查看履约进度与截止时间</span>
              </div>

              <div class="feedback-row">
                <el-button v-if="card.isbn" type="primary" link
                  @click="router.push({ name: 'CampusMarket', query: { isbn: card.isbn, edition: card.edition || '' } })"
                >查看同版二手</el-button>
                <el-button
                  v-if="card.batchId && card.flowMode === 1"
                  type="primary"
                  link
                  :disabled="pickupBusy"
                  @click="openPickup(card)"
                >领书预约 / 查看地点时间</el-button>
                <span class="feedback-spacer"></span>
                <el-button v-if="!card.recordId && (card.batchStatus >= 2 || !beforeCutoff(card.deadline, now))"
                  type="primary" link @click="goCase(card, 'MISSED_SELECTION')">申请补订</el-button>
                <el-button type="info" link @click="goCase(card, 'MISSING_BOOK')">缺书 / 找不到教材</el-button>
                <el-button type="info" link @click="goCase(card, 'WRONG_EDITION')">版本有误</el-button>
              </div>
            </article>
          </div>
        </el-card>
      </div>

      <el-card shadow="never" class="block">
        <template #header>
          <div class="section-head">
            <div class="section-title-wrap">
              <span class="section-title">待付款清单</span>
              <span class="section-tip">按应付金额逐行确认；批量支付仅处理已勾选项</span>
            </div>
            <el-button type="primary" link :loading="overviewLoading" @click="reloadAll">刷新列表</el-button>
          </div>
        </template>

        <el-alert
          v-if="failedPaymentCount > 0"
          class="state-alert"
          type="warning"
          :closable="false"
          show-icon
          :title="`有 ${failedPaymentCount} 笔支付失败，已保留失败原因`"
        >
          <div class="alert-body">
            <span>可点击“重试失败项”只重试失败记录，不会重复处理已成功记录。</span>
            <el-button size="small" type="warning" plain :loading="paying" @click="retryFailed">重试失败项</el-button>
          </div>
        </el-alert>

        <div v-if="!pendingPayments.length" class="inline-empty">{{ overviewError ? '书单加载失败，请刷新后查看待付款记录' : '暂无待付款的已选教材' }}</div>
        <div v-else class="payment-table-wrap">
          <el-table :data="pendingPayments" border stripe row-key="key" class="payment-table">
            <el-table-column label="" width="48" align="center">
              <template #default="{ row }">
                <el-checkbox
                  :model-value="checkedIds.includes(row.key)"
                  :disabled="paying"
                  @change="(val) => toggleChecked(row.key, val)"
                />
              </template>
            </el-table-column>
            <el-table-column label="教材" min-width="220">
              <template #default="{ row }">
                <div class="cell-main">《{{ row.title }}》</div>
                <div class="cell-sub">{{ row.courseName }}<span v-if="row.batchNo"> · {{ row.batchNo }}</span></div>
              </template>
            </el-table-column>
            <el-table-column label="类型" width="84" align="center">
              <template #default="{ row }">
                <el-tag :type="Number(row.bookType) === 2 ? 'warning' : 'primary'">{{ row.bookTypeName }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="服务端应付金额" width="140" align="right">
              <template #default="{ row }"><strong>{{ row.amountText }}</strong></template>
            </el-table-column>
            <el-table-column label="支付状态" min-width="180">
              <template #default="{ row }">
                <span v-if="paymentFailures[row.key]" class="pay-failure">失败：{{ paymentFailures[row.key].reason }}</span>
                <el-tag v-else type="warning" size="small">待支付</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="110" fixed="right">
              <template #default="{ row }">
                <el-button
                  type="primary"
                  link
                  :loading="paying && payingSingleKey === row.key"
                  :disabled="actionsDisabled || row.recordId == null || row.amountDue == null"
                  @click="paySingle(row)"
                >确认支付</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>

        <div v-if="pendingPayments.length" class="payment-footer">
          <div class="payment-total">
            已勾选 <strong>{{ selectedPaymentRows.length }}</strong> 本，勾选合计
            <strong>{{ selectedPaymentTotal.valid ? selectedPaymentTotal.totalText : '—' }}</strong>
          </div>
          <div class="payment-buttons">
            <el-button
              type="primary"
              :loading="paying && payingMode === 'selected'"
              :disabled="actionsDisabled || !selectedPaymentRows.length || selectedPaymentTotal.missingCount > 0"
              @click="paySelected"
            >支付勾选项（{{ selectedPaymentRows.length }}）</el-button>
            <el-button
              type="warning"
              plain
              :loading="paying && payingMode === 'retry'"
              :disabled="actionsDisabled || !retryPayments.length"
              @click="retryFailed"
            >重试失败项（{{ retryPayments.length }}）</el-button>
          </div>
        </div>
      </el-card>
    </template>

    <el-card shadow="never" class="block supplements-card">
      <template #header>
        <div class="section-head">
          <div class="section-title-wrap">
            <span class="section-title">我的增补单</span>
            <span class="section-tip">漏选补订等增补教材单独付款，不影响原购书清单</span>
          </div>
          <el-button type="primary" link :loading="supplementsLoading" @click="loadSupplements">刷新增补单</el-button>
        </div>
      </template>
      <el-alert
        v-if="supplementsAlert"
        class="state-alert"
        :type="supplementsAlert.type"
        :title="supplementsAlert.title"
        :closable="false"
        show-icon
      >
        <div class="alert-body">
          <span>{{ supplementsAlert.message }}</span>
          <el-button size="small" type="primary" plain :loading="supplementsLoading" @click="loadSupplements">重试加载增补单</el-button>
        </div>
      </el-alert>
      <div v-loading="supplementsLoading" class="supplements-body">
        <div v-if="supplements.length" class="my-supplement-grid">
          <article v-for="supp in supplements" :key="supp.id" class="my-supplement-card">
            <div class="my-supplement-top">
              <div class="supp-cover" :style="{ backgroundColor: coverColor(supp.title) }">{{ coverChar(supp.title) }}</div>
              <div class="my-supplement-main">
                <div class="book-title">{{ supp.title || '增补教材' }}</div>
                <div class="book-meta">{{ supp.courseName || '-' }} · {{ supp.author || '' }}<span v-if="supp.edition"> · 版次 {{ supp.edition }}</span></div>
                <div class="book-meta">ISBN {{ supp.isbn || '-' }} · 增补单 {{ supp.supplementNo || `#${supp.id}` }}</div>
              </div>
              <el-tag :type="supplementTagType(supp.status)">{{ supplementStatusText(supp.status) }}</el-tag>
            </div>
            <div class="supp-facts">
              <div><span>教材类型</span><strong>{{ bookTypeLabel(supp.bookType) }}</strong></div>
              <div><span>服务端应付金额</span><strong>{{ serverAmount(supp.payAmount) }}</strong></div>
              <div><span>缴费截止</span><strong>{{ formatDateTime(supp.expiresAt) }}</strong></div>
            </div>
            <div class="supp-remark" v-if="supp.remark">备注：{{ supp.remark }}</div>
            <div class="supp-foot">
              <span v-if="Number(supp.payStatus) === 1" class="paid-note">已付款 {{ serverAmount(supp.payAmount) }}<span v-if="supp.payTime"> · {{ formatDateTime(supp.payTime) }}</span></span>
              <span v-else-if="supp.stockSource" class="muted-tip">书源：{{ supp.stockSource }}</span>
              <span v-else class="muted-tip">创建于 {{ formatDateTime(supp.createdAt) }}</span>
              <div class="supp-actions">
                <el-button
                  v-if="canPaySupplement(supp)"
                  type="primary"
                  size="small"
                  :loading="supplementBusyKey === `pay:${supp.id}`"
                  :disabled="!!supplementBusyKey"
                  @click="paySupplement(supp)"
                >确认支付</el-button>
                <el-button
                  v-if="canCancelSupplement(supp)"
                  type="danger"
                  plain
                  size="small"
                  :loading="supplementBusyKey === `cancel:${supp.id}`"
                  :disabled="!!supplementBusyKey"
                  @click="cancelSupplement(supp)"
                >取消增补单</el-button>
              </div>
            </div>
          </article>
        </div>
        <div v-else-if="!supplementsLoading && !supplementsError" class="inline-empty">暂无增补单</div>
      </div>
    </el-card>

    <el-card shadow="never" class="block history-card">
      <template #header>
        <div class="section-head">
          <div class="section-title-wrap">
            <span class="section-title">历史选书记录</span>
            <span class="section-tip">只读展示旧流程与历史数据</span>
          </div>
          <el-button type="primary" link :loading="ordersLoading" @click="loadOrders">刷新历史记录</el-button>
        </div>
      </template>
      <el-alert
        v-if="ordersAlert"
        class="state-alert"
        :type="ordersAlert.type"
        :title="ordersAlert.title"
        :closable="false"
        show-icon
      >
        <div class="alert-body">
          <span>{{ ordersAlert.message }}</span>
          <el-button size="small" type="primary" plain :loading="ordersLoading" @click="loadOrders">重试加载历史记录</el-button>
        </div>
      </el-alert>
      <div class="history-table-wrap">
        <el-table v-loading="ordersLoading" :data="orders" border stripe :empty-text="ordersEmptyText">
          <el-table-column label="教材 / 课程" min-width="210">
            <template #default="{ row }">
              <div class="cell-main">{{ row.textbookTitle || row.title || '-' }}</div>
              <div class="cell-sub">{{ row.courseName || '-' }}<span v-if="row.batchName || row.batchNo"> · {{ row.batchName || row.batchNo }}</span></div>
            </template>
          </el-table-column>
          <el-table-column label="类型" width="80" align="center">
            <template #default="{ row }">
              <el-tag :type="Number(row.bookType) === 2 ? 'warning' : 'primary'">{{ row.bookTypeName || bookTypeLabel(row.bookType) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="应付金额" width="100" align="right">
            <template #default="{ row }">{{ serverAmount(row.amountDue) }}</template>
          </el-table-column>
          <el-table-column label="批次状态" width="96" align="center">
            <template #default="{ row }">
              <el-tag :type="row.batchStatus === 1 && beforeCutoff(row.deadline, now) ? 'success' : 'info'">
                {{ row.batchStatus === 1 && !beforeCutoff(row.deadline, now) ? '已截止' : row.batchStatusName }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="缴费" width="94" align="center">
            <template #default="{ row }">
              <el-tag :type="Number(row.payStatus) === 1 ? 'success' : 'info'">{{ row.payStatusName || (Number(row.payStatus) === 1 ? '已缴费' : '未缴费') }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="领书" width="94" align="center">
            <template #default="{ row }">
              <el-tag :type="Number(row.receiveStatus) === 1 ? 'success' : 'info'">{{ row.receiveStatusName || (Number(row.receiveStatus) === 1 ? '已领取' : '未领取') }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="缴费时间" width="140">
            <template #default="{ row }">{{ formatDateTime(row.payTime) }}</template>
          </el-table-column>
          <el-table-column label="领书时间" width="140">
            <template #default="{ row }">{{ formatDateTime(row.receiveTime) }}</template>
          </el-table-column>
        </el-table>
      </div>
    </el-card>

    <el-dialog v-model="pickupVisible" title="领书预约 / 地点时间" width="720px" class="pickup-dialog" destroy-on-close>
      <div class="pickup-head">
        <div class="pickup-title">{{ pickupBatch?.label || '领书预约' }}</div>
        <el-button size="small" :loading="pickupLoading" @click="loadPickup()">刷新</el-button>
      </div>
      <el-alert
        v-if="pickupError"
        class="state-alert"
        type="error"
        :title="'领书预约加载失败'"
        :closable="false"
        show-icon
      >
        <div class="alert-body">
          <span>{{ pickupErrorMessage }}</span>
          <el-button size="small" type="primary" plain :loading="pickupLoading" @click="loadPickup()">重试</el-button>
        </div>
      </el-alert>

      <div v-loading="pickupLoading" class="pickup-body">
        <el-alert
          v-if="pickupAppointment"
          class="state-alert"
          :type="appointmentCancellable(pickupAppointment) ? 'success' : 'info'"
          :closable="false"
          show-icon
          :title="`我的预约：${appointmentStatusText(pickupAppointment)}${appointmentSlotText(pickupAppointment) ? ' · ' + appointmentSlotText(pickupAppointment) : ''}`"
        >
          <div class="alert-body">
            <span>{{ appointmentCancellable(pickupAppointment) ? '如需改约，请先取消当前预约后再选择其他时段。' : '该预约已结束或已取消，不可再取消。' }}</span>
            <el-button
              v-if="appointmentCancellable(pickupAppointment)"
              size="small"
              type="danger"
              plain
              :loading="pickupBusy"
              @click="cancelAppointment"
            >取消预约</el-button>
          </div>
        </el-alert>

        <p v-if="!pickupLoading && !pickupError && !finishedAppointment" class="muted-tip">
          {{ pickupEligible ? '预约只保留时段，请在教务确认备齐后前往领取。' : '本批次暂无已付待领教材，可以查看时段。' }}
        </p>
        <div v-if="pickupSlots.length" class="slot-list">
          <article v-for="slot in pickupSlots" :key="slot.id" class="slot-card" :class="{ mine: slotIsMine(slot) }">
            <div class="slot-main">
              <div class="slot-location">{{ slot.location || '地点待通知' }}</div>
              <div class="slot-time">{{ formatDateTime(slot.startTime) }} 至 {{ formatDateTime(slot.endTime) }}</div>
              <div class="slot-counts">
                容量 {{ slot.capacity ?? '-' }} 人 · 已约 {{ slot.bookedCount ?? 0 }} 人 · 剩余
                <strong :class="{ zero: slotRemaining(slot) <= 0 }">{{ slotRemaining(slot) }}</strong> 个
              </div>
            </div>
            <div class="slot-action">
              <el-tag v-if="slotIsMine(slot)" type="success">当前预约</el-tag>
              <el-button
                v-else
                type="primary"
                size="small"
                :loading="pickupBusy && pickupBusyKey === `book:${slot.id}`"
                :disabled="!pickupEligible || !beforeCutoff(slot.endTime, now) || pickupBusy || slotRemaining(slot) <= 0 || activeAppointment || finishedAppointment"
                @click="bookSlot(slot)"
              >{{ !beforeCutoff(slot.endTime, now) ? '已结束' : slotRemaining(slot) <= 0 ? '已约满' : (finishedAppointment ? '预约已完成' : (activeAppointment ? '已有预约' : '预约此时段')) }}</el-button>
            </div>
          </article>
        </div>
        <el-empty v-else-if="!pickupLoading && !pickupError" description="该批次暂无可预约时段" :image-size="70" />
      </div>
      <template #footer>
        <el-button @click="pickupVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/utils/request'
import { beforeCutoff } from '@/utils/studentOrders'
import { describeLoadFailure, errorText } from '@/utils/loadErrors'
import {
  formatDateTime,
  serverAmount,
  bookTypeLabel,
  choiceStateLabel,
  describeCardProgress,
  buildPendingPayments,
  caseTarget,
  allSeatsTaken,
  canChooseNew,
  cardStillOpen,
  paymentConfirmMessage,
  paymentSelectionTotal,
  recordPaymentFailures,
  runPaymentQueue,
  selectRetryPayments,
  toggleCheckedPayment
} from '@/utils/phase2'

const route = useRoute()
const router = useRouter()
const now = ref(Date.now())
const semesterQuery = ref(typeof route.query.semester === 'string' ? route.query.semester : '')

const overview = ref(null)
const overviewHasData = ref(false)
const overviewLoading = ref(false)
const overviewError = ref(null)
let overviewSeq = 0
const cards = computed(() => Array.isArray(overview.value?.cards) ? overview.value.cards : [])
const overviewAlert = computed(() => overviewError.value
  ? describeLoadFailure(overviewError.value, { subject: '购书信息', hasCache: overviewHasData.value })
  : null)
const summaryView = computed(() => {
  const s = overview.value?.summary || {}
  return {
    semester: overview.value?.semester || semesterQuery.value.trim() || '-',
    courseCount: s.courseCount ?? '-',
    confirmedCourses: s.confirmedCourses ?? '-',
    pendingCourses: s.pendingCourses ?? '-',
    nearestDeadline: s.nearestDeadline ? formatDateTime(s.nearestDeadline) : '-'
  }
})

const courseGroups = computed(() => {
  const groups = []
  const lookup = new Map()
  for (const card of cards.value) {
    const key = String(card.courseId ?? card.courseCode ?? card.courseName ?? 'course')
    if (!lookup.has(key)) {
      const group = {
        key,
        courseName: card.courseName || '未命名课程',
        courseCode: card.courseCode || '',
        teacherName: card.teacherName || '-',
        cards: []
      }
      lookup.set(key, group)
      groups.push(group)
    }
    lookup.get(key).cards.push(card)
  }
  return groups
})

const orders = ref([])
const ordersHasData = ref(false)
const ordersLoading = ref(false)
const ordersError = ref(null)
let ordersSeq = 0
const ordersAlert = computed(() => ordersError.value
  ? describeLoadFailure(ordersError.value, { subject: '历史选书记录', hasCache: ordersHasData.value })
  : null)
const ordersEmptyText = computed(() => {
  if (!ordersError.value) return '还没有历史选书记录'
  return ordersHasData.value ? '上次成功加载时还没有历史选书记录' : '历史记录加载失败，请点击重试'
})

const supplements = ref([])
const supplementsHasData = ref(false)
const supplementsLoading = ref(false)
const supplementsError = ref(null)
const supplementBusyKey = ref('')
let supplementsSeq = 0
const supplementsAlert = computed(() => supplementsError.value
  ? describeLoadFailure(supplementsError.value, { subject: '增补单', hasCache: supplementsHasData.value })
  : null)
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

function supplementStatusText(status) {
  return SUPPLEMENT_STATUS_LABELS[status] || status || '待处理'
}

function supplementTagType(status) {
  if (status === 'COMPLETED' || status === 'READY') return 'success'
  if (status === 'PENDING_PAYMENT') return 'warning'
  if (['CANCELLED', 'EXPIRED', 'REFUNDED'].includes(status)) return 'info'
  if (['PAID', 'TO_PURCHASE', 'ORDERED'].includes(status)) return 'primary'
  return 'info'
}

function canPaySupplement(supp) {
  return !supplementsError.value && supp?.id != null && Number(supp.payStatus) === 0
    && supp.status === 'PENDING_PAYMENT' && beforeCutoff(supp.expiresAt, now.value)
}

function canCancelSupplement(supp) {
  return canPaySupplement(supp)
}

function rawNumber(value) {
  if (value == null || value === '') return null
  const number = Number(value)
  return Number.isFinite(number) ? number : null
}

function hasNoOldSeat(card) {
  const remain = rawNumber(card?.oldRemain)
  return remain != null && remain <= 0
}

function choiceTagType(state) {
  return { SELECTED: 'success', SELF: 'success', WAITLIST: 'warning', NOT_SELECTED: 'info' }[state] || 'info'
}

function coverChar(title) {
  const text = String(title || '书').trim()
  return text ? text[0] : '书'
}

function coverColor(title) {
  const palette = ['#409eff', '#67c23a', '#e6a23c', '#8e7cc3', '#36a3a3', '#d4778a', '#5b8ff9']
  const text = String(title || '')
  let hash = 0
  for (let i = 0; i < text.length; i += 1) hash = (hash * 31 + text.charCodeAt(i)) >>> 0
  return palette[hash % palette.length]
}

async function loadOverview({ silent = false } = {}) {
  const seq = ++overviewSeq
  if (!silent) overviewLoading.value = true
  try {
    const semester = semesterQuery.value.trim()
    const data = await request.get('/student/purchase/overview', {
      params: semester ? { semester } : undefined
    })
    if (seq !== overviewSeq) return
    overview.value = data && typeof data === 'object' ? data : { summary: {}, cards: [] }
    overviewHasData.value = true
    overviewError.value = null
  } catch (err) {
    if (seq !== overviewSeq) return
    overviewError.value = err || new Error('加载购书信息失败')
  } finally {
    if (seq === overviewSeq) overviewLoading.value = false
  }
}

async function loadOrders({ silent = false } = {}) {
  const seq = ++ordersSeq
  if (!silent) ordersLoading.value = true
  try {
    const data = await request.get('/student/orders')
    if (seq !== ordersSeq) return
    orders.value = Array.isArray(data) ? data : (Array.isArray(data?.list) ? data.list : [])
    ordersHasData.value = true
    ordersError.value = null
  } catch (err) {
    if (seq !== ordersSeq) return
    ordersError.value = err || new Error('加载历史记录失败')
  } finally {
    if (seq === ordersSeq) ordersLoading.value = false
  }
}

async function reloadOverview() {
  await loadOverview()
}

async function loadSupplements({ silent = false } = {}) {
  const seq = ++supplementsSeq
  if (!silent) supplementsLoading.value = true
  try {
    const data = await request.get('/student/supplements')
    if (seq !== supplementsSeq) return
    supplements.value = Array.isArray(data) ? data : (Array.isArray(data?.list) ? data.list : [])
    supplementsHasData.value = true
    supplementsError.value = null
  } catch (err) {
    if (seq !== supplementsSeq) return
    supplementsError.value = err || new Error('加载增补单失败')
  } finally {
    if (seq === supplementsSeq) supplementsLoading.value = false
  }
}

async function reloadAll() {
  await Promise.all([loadOverview(), loadOrders(), loadSupplements()])
}

async function reloadAfterChange() {
  await Promise.all([loadOverview({ silent: true }), loadOrders({ silent: true }), loadSupplements({ silent: true })])
  overviewLoading.value = false
  ordersLoading.value = false
  supplementsLoading.value = false
}

// ---------- 选书 / 自备 / 候补 ----------
const actingKey = ref('')
const pickupBusy = ref(false)
const pickupBusyKey = ref('')

function actionKey(card, action) {
  return `${card?.orderItemId ?? card?.recordId}:${action}`
}

function canActOn(card) {
  return card?.actionable === true && !overviewError.value && !overviewLoading.value && cardStillOpen(card, now.value)
}

function isClosedUnpaid(card) {
  return card.recordId != null && card.payStatus === 0
    && (card.batchStatus >= 2 || !beforeCutoff(card.deadline, now.value))
}

async function runAction(card, action, task, successText) {
  if (!canActOn(card) || actingKey.value) return
  actingKey.value = actionKey(card, action)
  try {
    await task()
    if (successText) ElMessage.success(successText)
    await reloadAfterChange()
  } catch {
    // 请求拦截器已给出后端错误；刷新以同步最新名额/状态。
    await reloadAfterChange()
  } finally {
    actingKey.value = ''
  }
}

async function chooseBook(card, bookType) {
  if (!canActOn(card) || card.orderItemId == null) return
  const key = actionKey(card, bookType === 1 ? 'new' : 'old')
  if (actingKey.value) return
  actingKey.value = key
  try {
    await request.post('/student/orders', { orderItemId: card.orderItemId, bookType })
    ElMessage.success(bookType === 2 ? '已选择旧书，请尽快缴费' : '已选择新书，请尽快缴费')
    await reloadAfterChange()
  } catch (err) {
    const full = errorText(err)
    if (card.flowMode === 1 && bookType === 2 && full.includes('名额已满')) {
      let join = false
      try {
        await ElMessageBox.confirm('旧书名额已满，是否登记旧书候补？', '候补旧书', {
          confirmButtonText: '登记候补', cancelButtonText: '暂不候补', type: 'warning'
        })
        join = true
      } catch {
        join = false
      }
      if (join && card.orderItemId != null) {
        try {
          await request.post(`/student/purchase/items/${card.orderItemId}/waitlist`)
          ElMessage.success('已登记旧书候补，请留意通知')
        } catch {
          // 请求拦截器已提示错误
        }
      }
    }
    await reloadAfterChange()
  } finally {
    actingKey.value = ''
  }
}

function joinWaitlist(card) {
  return runAction(card, 'waitlist', async () => {
    await request.post(`/student/purchase/items/${card.orderItemId}/waitlist`)
  }, '已登记旧书候补，请留意通知')
}

async function cancelWaitlist(card) {
  if (!canActOn(card) || card.waitlistId == null) return
  try {
    await ElMessageBox.confirm('确定取消旧书候补吗？', '取消候补', {
      confirmButtonText: '取消候补', cancelButtonText: '保留', type: 'warning'
    })
  } catch {
    return
  }
  return runAction(card, 'cancelWait', async () => {
    await request.delete(`/student/purchase/waitlist/${card.waitlistId}`)
  }, '已取消旧书候补')
}

async function changeType(card, targetType) {
  if (!canActOn(card) || card.recordId == null) return
  if (card.flowMode === 1 && targetType === 2 && hasNoOldSeat(card) && Number(card.bookType) !== 2) {
    let confirmed = false
    try {
      await ElMessageBox.confirm('旧书名额已满。是否取消当前未付款的选书，并登记旧书候补？', '候补旧书', {
        confirmButtonText: '取消原选择并候补', cancelButtonText: '返回', type: 'warning'
      })
      confirmed = true
    } catch {
      confirmed = false
    }
    if (!confirmed) return
    if (actingKey.value) return
    actingKey.value = actionKey(card, 'changeOld')
    try {
      await request.post(`/student/purchase/items/${card.orderItemId}/waitlist`, { replaceRecordId: card.recordId })
      ElMessage.success('已取消原选择并登记旧书候补')
    } catch {
      // 请求拦截器已提示
    } finally {
      actingKey.value = ''
      await reloadAfterChange()
    }
    return
  }
  return runAction(card, targetType === 1 ? 'changeNew' : 'changeOld', async () => {
    await request.put(`/student/orders/${card.recordId}/book-type`, { bookType: targetType })
  }, targetType === 1 ? '已改选新书' : '已改选旧书')
}

async function cancelSelection(card) {
  if (!canActOn(card) || card.recordId == null) return
  try {
    await ElMessageBox.confirm(`确定取消《${card.title || '该教材'}》的选书记录吗？`, '取消选书', {
      confirmButtonText: '取消选书', cancelButtonText: '返回', type: 'warning'
    })
  } catch {
    return
  }
  return runAction(card, 'cancelSelect', async () => {
    await request.delete(`/student/orders/${card.recordId}`)
  }, '已取消选书')
}

async function selfBook(card) {
  if (!canActOn(card) || card.orderItemId == null || Number(card.payStatus) === 1) return
  try {
    await ElMessageBox.confirm(`确认《${card.title || '该教材'}》已自备吗？确认后无需缴费，可随时撤回。`, '我已自备', {
      confirmButtonText: '确认自备', cancelButtonText: '返回', type: 'warning'
    })
  } catch {
    return
  }
  return runAction(card, 'self', async () => {
    await request.post(`/student/purchase/items/${card.orderItemId}/self`, {})
  }, '已登记自备')
}

async function withdrawSelf(card) {
  if (!canActOn(card) || card.orderItemId == null) return
  try {
    await ElMessageBox.confirm('确定撤回自备吗？撤回后请重新选择教材。', '撤回自备', {
      confirmButtonText: '撤回', cancelButtonText: '返回', type: 'warning'
    })
  } catch {
    return
  }
  return runAction(card, 'withdrawSelf', async () => {
    await request.delete(`/student/purchase/items/${card.orderItemId}/self`)
  }, '已撤回自备')
}

function goCase(card, category) {
  const label = { WRONG_EDITION: '版本有误', MISSING_BOOK: '缺书', MISSED_SELECTION: '申请补订' }[category]
  const query = { create: '1', category, title: label + ' · ' + (card.title || ''), ...caseTarget(card) }
  router.push({ path: '/student/cases', query })
}

// ---------- 待付款清单 ----------
const pendingPayments = computed(() => overviewError.value ? [] : buildPendingPayments(cards.value, now.value))
const checkedIds = ref([])
const paymentFailures = ref({})
const paying = ref(false)
const payingMode = ref('')
const payingSingleKey = ref('')

const selectedPaymentRows = computed(() => pendingPayments.value.filter(item => checkedIds.value.includes(item.key)))
const selectedPaymentTotal = computed(() => paymentSelectionTotal(selectedPaymentRows.value))
const retryPayments = computed(() => selectRetryPayments(pendingPayments.value, paymentFailures.value))
const failedPaymentCount = computed(() => retryPayments.value.length)
const actionsDisabled = computed(() => Boolean(actingKey.value) || paying.value || pickupBusy.value || overviewLoading.value || !!overviewError.value)

watch(pendingPayments, (list) => {
  const validKeys = new Set(list.map(item => item.key))
  checkedIds.value = checkedIds.value.filter(key => validKeys.has(key))
  const next = {}
  for (const [key, value] of Object.entries(paymentFailures.value)) {
    if (validKeys.has(key)) next[key] = value
  }
  paymentFailures.value = next
})

function toggleChecked(key, checked) {
  if (paying.value) return
  checkedIds.value = toggleCheckedPayment(checkedIds.value, key, checked)
}

async function doPay(rows, mode) {
  if (actionsDisabled.value) return
  const list = Array.isArray(rows) ? rows.filter(Boolean) : []
  if (!list.length) {
    ElMessage.warning('请先勾选要支付的待付款记录')
    return
  }
  if (list.some(row => row.recordId == null)) {
    ElMessage.warning('部分记录缺少支付标识，请刷新后重试')
    return
  }
  if (list.some(row => row.amountDue == null)) {
    ElMessage.warning('部分记录暂未获取服务端应付金额，请刷新后重试')
    return
  }
  try {
    await ElMessageBox.confirm(paymentConfirmMessage(list), list.length > 1 ? `确认支付 ${list.length} 项` : '确认支付', {
      confirmButtonText: '确认支付',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  const valid = buildPendingPayments(cards.value)
  if (actionsDisabled.value || list.some(row => !valid.some(item => item.key === row.key
    && item.bookType === row.bookType && item.amountDue === row.amountDue))) {
    ElMessage.warning('书单状态已变化，请刷新后重新确认')
    return
  }
  paying.value = true
  payingMode.value = mode
  payingSingleKey.value = mode === 'single' && list.length === 1 ? list[0].key : ''
  try {
    const summary = await runPaymentQueue(list, async (item) => request.post(`/student/orders/${item.recordId}/pay`, {
      bookType: item.bookType,
      amountDue: item.amountDue
    }))
    paymentFailures.value = recordPaymentFailures(paymentFailures.value, summary.results)
    const successKeys = new Set(summary.successes.map(item => item.key))
    checkedIds.value = checkedIds.value.filter(key => !successKeys.has(key))
    if (summary.failedCount === 0) {
      ElMessage.success(summary.message)
    } else if (summary.successCount > 0) {
      ElMessage({ type: 'warning', message: `${summary.message}，失败项已保留，可点击“重试失败项”。`, duration: 5000 })
    } else {
      ElMessage({ type: 'error', message: `${summary.message}，请查看失败原因后重试。`, duration: 5000 })
    }
    await reloadAfterChange()
  } finally {
    paying.value = false
    payingMode.value = ''
    payingSingleKey.value = ''
  }
}

function paySingle(row) {
  return doPay([row], 'single')
}

function paySelected() {
  return doPay(selectedPaymentRows.value, 'selected')
}

function retryFailed() {
  return doPay(retryPayments.value, 'retry')
}

// ---------- 增补单 ----------
async function paySupplement(supp) {
  if (!canPaySupplement(supp) || supplementBusyKey.value) return
  try {
    await ElMessageBox.confirm(
      `确认支付增补单《${supp.title || '增补教材'}》${serverAmount(supp.payAmount)} 吗？`,
      '支付增补单',
      { confirmButtonText: '确认支付', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  if (!canPaySupplement(supp) || !beforeCutoff(supp.expiresAt, Date.now())) return
  supplementBusyKey.value = `pay:${supp.id}`
  try {
    const res = await request.post(`/student/supplements/${supp.id}/pay`)
    const ready = res?.ready === true || res?.ready === 1
    ElMessage.success(ready ? '支付成功，增补教材已可领取，请留意领书通知' : '支付成功，请留意后续采购与领取进度')
    await loadSupplements()
  } catch {
    // 请求拦截器已提示错误
  } finally {
    supplementBusyKey.value = ''
  }
}

async function cancelSupplement(supp) {
  if (!supp || supp.id == null || supplementBusyKey.value) return
  try {
    await ElMessageBox.confirm(
      `确定取消增补单《${supp.title || '增补教材'}》吗？${Number(supp.payStatus) === 1 ? '已付款记录的退款以教务后续处理为准。' : ''}`,
      '取消增补单',
      { confirmButtonText: '取消增补单', cancelButtonText: '保留', type: 'warning' }
    )
  } catch {
    return
  }
  supplementBusyKey.value = `cancel:${supp.id}`
  try {
    await request.post(`/student/supplements/${supp.id}/cancel`)
    ElMessage.success('增补单已取消')
    await loadSupplements()
  } catch {
    // 请求拦截器已提示错误
  } finally {
    supplementBusyKey.value = ''
  }
}

// ---------- 领书预约 ----------
const pickupVisible = ref(false)
const pickupLoading = ref(false)
const pickupError = ref(null)
const pickupBatch = ref(null)
const pickupSlots = ref([])
const pickupEligible = ref(false)
const pickupAppointment = ref(null)
let pickupSeq = 0

const pickupErrorMessage = computed(() => errorText(pickupError.value) || '请稍后重试')
const activeAppointment = computed(() => pickupAppointment.value && appointmentCancellable(pickupAppointment.value))
const finishedAppointment = computed(() => String(pickupAppointment.value?.status || '').trim().toUpperCase() === 'COMPLETED')

function appointmentCancellable(appointment) {
  if (!appointment || appointment.id == null) return false
  const status = String(appointment.status || '').trim().toUpperCase()
  if (!status) return true
  if (['CANCELLED', 'CANCELED', 'COMPLETED', 'FINISHED'].includes(status)) return false
  return !status.includes('CANCEL') && !status.includes('COMPLET') && !status.includes('取消') && !status.includes('完成')
}

function appointmentStatusText(appointment) {
  const status = String(appointment?.status || '').trim().toUpperCase()
  const labels = { BOOKED: '已预约', RESERVED: '已预约', ACTIVE: '已预约', CANCELLED: '已取消', CANCELED: '已取消', COMPLETED: '已完成' }
  return labels[status] || appointment?.statusName || appointment?.status || (appointment?.id != null ? '已预约' : '-')
}

function appointmentSlotText(appointment) {
  const slot = pickupSlots.value.find(item => item.id === appointment?.slotId)
  if (!slot) return ''
  return `${slot.location || ''} ${formatDateTime(slot.startTime)}-${formatDateTime(slot.endTime)}`.trim()
}

function slotRemaining(slot) {
  if (slot?.remaining != null && Number.isFinite(Number(slot.remaining))) return Math.max(0, Number(slot.remaining))
  return Math.max(0, (Number(slot?.capacity) || 0) - (Number(slot?.bookedCount) || 0))
}

function slotIsMine(slot) {
  return pickupAppointment.value?.id != null && pickupAppointment.value?.slotId === slot.id && appointmentCancellable(pickupAppointment.value)
}

async function loadPickup(batchId = pickupBatch.value?.batchId) {
  if (batchId == null) return
  const seq = ++pickupSeq
  pickupLoading.value = true
  pickupEligible.value = false
  pickupError.value = null
  try {
    const data = await request.get('/student/purchase/pickup', { params: { batchId } })
    if (seq !== pickupSeq) return
    pickupEligible.value = data?.canBook === true
    pickupSlots.value = Array.isArray(data?.slots) ? data.slots : []
    pickupAppointment.value = data?.appointment || null
  } catch (err) {
    if (seq !== pickupSeq) return
    pickupError.value = err || new Error('领书预约加载失败')
  } finally {
    if (seq === pickupSeq) pickupLoading.value = false
  }
}

function openPickup(card) {
  if (card?.batchId == null) return
  pickupBatch.value = {
    batchId: card.batchId,
    label: `${card.courseName || ''} · ${card.batchNo || '领书批次'}`
  }
  pickupSlots.value = []
  pickupAppointment.value = null
  pickupError.value = null
  pickupVisible.value = true
  loadPickup(card.batchId)
}

async function bookSlot(slot) {
  if (pickupBusy.value || !pickupEligible.value || !slot || !beforeCutoff(slot.endTime, Date.now())) return
  if (activeAppointment.value) {
    ElMessage.warning('已有有效预约，如需改约请先取消当前预约')
    return
  }
  if (slotRemaining(slot) <= 0) {
    ElMessage.warning('该时段已约满，请选择其他时段')
    return
  }
  try {
    await ElMessageBox.confirm(
      `确认预约 ${formatDateTime(slot.startTime)} 至 ${formatDateTime(slot.endTime)}，地点：${slot.location || '待通知'}？`,
      '领书预约',
      { confirmButtonText: '确认预约', cancelButtonText: '取消', type: 'info' }
    )
  } catch {
    return
  }
  pickupBusy.value = true
  pickupBusyKey.value = `book:${slot.id}`
  try {
    await request.post('/student/purchase/pickup/appointments', { slotId: slot.id })
    ElMessage.success('预约成功')
    await loadPickup()
  } catch {
    // 请求拦截器已提示
  } finally {
    pickupBusy.value = false
    pickupBusyKey.value = ''
  }
}

async function cancelAppointment() {
  const appointment = pickupAppointment.value
  if (pickupBusy.value || !appointmentCancellable(appointment)) return
  try {
    await ElMessageBox.confirm('确定取消当前领书预约吗？', '取消预约', {
      confirmButtonText: '取消预约', cancelButtonText: '保留', type: 'warning'
    })
  } catch {
    return
  }
  pickupBusy.value = true
  pickupBusyKey.value = `cancel:${appointment.id}`
  try {
    await request.delete(`/student/purchase/pickup/appointments/${appointment.id}`)
    ElMessage.success('已取消预约')
    await loadPickup()
  } catch {
    // 请求拦截器已提示
  } finally {
    pickupBusy.value = false
    pickupBusyKey.value = ''
  }
}

let clock
onMounted(() => {
  reloadAll()
  clock = setInterval(() => {
    const previous = now.value
    now.value = Date.now()
    if (cards.value.some(card => cardStillOpen(card, previous) && !cardStillOpen(card, now.value))) {
      reloadAfterChange()
    } else if (supplements.value.some(supp => supp.status === 'PENDING_PAYMENT'
      && beforeCutoff(supp.expiresAt, previous) && !beforeCutoff(supp.expiresAt, now.value))) {
      loadSupplements()
    }
  }, 1000)
})
onUnmounted(() => clearInterval(clock))
</script>

<style scoped>
.purchase-page {
  max-width: 1240px;
}
.block {
  margin-bottom: 16px;
}
.hero-card {
  background: linear-gradient(135deg, #ffffff 0%, #f4f9ff 100%);
}
.hero-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}
h2 {
  margin: 0 0 6px;
  color: #303133;
  font-size: 20px;
}
.hero-tip {
  margin: 0;
  color: #606266;
  font-size: 13px;
  line-height: 20px;
}
.semester-tools {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.summary-grid {
  display: grid;
  grid-template-columns: minmax(260px, 1.8fr) minmax(130px, 0.7fr) minmax(190px, 1fr);
  gap: 12px;
  margin-top: 16px;
  padding-top: 14px;
  border-top: 1px solid #e4edf7;
}
.summary-item {
  display: flex;
  flex-direction: column;
  gap: 5px;
  min-width: 0;
}
.summary-label {
  color: #909399;
  font-size: 12px;
}
.summary-item strong {
  color: #303133;
  font-size: 15px;
  line-height: 22px;
  word-break: break-word;
}
.summary-main strong {
  color: #409eff;
  font-size: 17px;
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
.loading-box {
  min-height: 150px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #909399;
  background: #ffffff;
  border-radius: 6px;
  margin-bottom: 16px;
}
.empty-card {
  background: #ffffff;
  border-radius: 6px;
}
.group-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.group-title-wrap {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.group-title {
  font-size: 16px;
  font-weight: 600;
  color: #303133;
}
.group-code,
.group-teacher,
.group-count {
  color: #909399;
  font-size: 12px;
}
.book-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(330px, 1fr));
  gap: 14px;
}
.book-card {
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  padding: 14px;
  background: #ffffff;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 11px;
}
.book-top {
  display: flex;
  align-items: flex-start;
  gap: 12px;
}
.book-cover {
  width: 58px;
  height: 76px;
  border-radius: 5px;
  color: #ffffff;
  font-size: 26px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  box-shadow: inset -5px 0 0 rgba(0, 0, 0, 0.08);
}
.book-main {
  flex: 1;
  min-width: 0;
}
.book-title {
  color: #303133;
  font-weight: 600;
  font-size: 15px;
  line-height: 22px;
  word-break: break-word;
}
.book-meta {
  color: #909399;
  font-size: 12px;
  line-height: 19px;
  word-break: break-word;
}
.state-tag {
  flex-shrink: 0;
}
.price-row {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
  padding: 9px 10px;
  background: #fafcff;
  border-radius: 6px;
  border: 1px solid #edf2f8;
}
.price-item {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}
.price-item span {
  color: #909399;
  font-size: 11px;
}
.price-item strong {
  color: #303133;
  font-size: 14px;
}
.stock-row,
.progress-row,
.card-actions,
.feedback-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.progress-row {
  justify-content: space-between;
}
.progress-text {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.deadline {
  color: #909399;
  font-size: 12px;
}
.paid-note {
  color: #67c23a;
  font-size: 12px;
}
.card-actions {
  padding-top: 4px;
}
.card-actions .el-button + .el-button {
  margin-left: 0;
}
.muted-tip,
.readonly-tip {
  color: #909399;
  font-size: 12px;
  line-height: 20px;
}
.feedback-row {
  justify-content: space-between;
  padding-top: 8px;
  border-top: 1px dashed #ebeef5;
  gap: 4px 10px;
}
.feedback-spacer {
  flex: 1;
}
.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
}
.section-title-wrap {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.section-title {
  font-size: 16px;
  font-weight: 600;
  color: #303133;
}
.section-tip {
  color: #909399;
  font-size: 12px;
}
.inline-empty {
  color: #909399;
  font-size: 13px;
  padding: 16px 0;
  text-align: center;
}
.payment-table-wrap,
.history-table-wrap {
  width: 100%;
  overflow-x: auto;
}
.payment-table {
  min-width: 760px;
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
.pay-failure {
  color: #f56c6c;
  font-size: 12px;
  line-height: 18px;
  word-break: break-word;
}
.payment-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-top: 14px;
}
.payment-total {
  color: #606266;
  font-size: 13px;
}
.payment-total strong {
  color: #409eff;
}
.payment-buttons {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
.payment-buttons .el-button + .el-button {
  margin-left: 0;
}
.supplements-body {
  min-height: 50px;
}
.my-supplement-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(330px, 1fr));
  gap: 12px;
}
.my-supplement-card {
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  padding: 13px;
  background: #ffffff;
  display: flex;
  flex-direction: column;
  gap: 9px;
  min-width: 0;
}
.my-supplement-top {
  display: flex;
  align-items: flex-start;
  gap: 10px;
}
.supp-cover {
  width: 44px;
  height: 58px;
  border-radius: 4px;
  color: #fff;
  font-size: 20px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}
.my-supplement-main {
  flex: 1;
  min-width: 0;
}
.supp-facts {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
  padding: 8px 10px;
  border-radius: 6px;
  background: #fafcff;
  border: 1px solid #edf2f8;
}
.supp-facts div {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}
.supp-facts span {
  color: #909399;
  font-size: 11px;
}
.supp-facts strong {
  color: #303133;
  font-size: 13px;
  word-break: break-word;
}
.supp-remark {
  color: #606266;
  font-size: 12px;
  line-height: 19px;
  white-space: pre-line;
}
.supp-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
}
.supp-actions {
  display: flex;
  gap: 8px;
  margin-left: auto;
}
.supp-actions .el-button + .el-button {
  margin-left: 0;
}
.pickup-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
}
.pickup-title {
  color: #303133;
  font-weight: 600;
}
.pickup-body {
  min-height: 100px;
}
.slot-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.slot-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 14px;
  border: 1px solid #e4e7ed;
  border-radius: 7px;
  flex-wrap: wrap;
}
.slot-card.mine {
  border-color: #67c23a;
  background: #f6fcf4;
}
.slot-main {
  min-width: 0;
  flex: 1;
}
.slot-location {
  color: #303133;
  font-weight: 600;
  line-height: 22px;
}
.slot-time {
  color: #606266;
  font-size: 13px;
  line-height: 21px;
}
.slot-counts {
  color: #909399;
  font-size: 12px;
  line-height: 20px;
}
.slot-counts strong {
  color: #409eff;
}
.slot-counts strong.zero {
  color: #f56c6c;
}
.slot-action {
  flex-shrink: 0;
}

@media (max-width: 768px) {
  .book-grid,
  .my-supplement-grid {
    grid-template-columns: 1fr;
  }
  .summary-grid {
    grid-template-columns: 1fr;
  }
  .semester-tools {
    width: 100%;
  }
  .semester-tools .el-input {
    flex: 1;
    min-width: 160px;
  }
  .price-row {
    grid-template-columns: 1fr 1fr;
  }
  .feedback-row {
    justify-content: flex-start;
  }
  .feedback-spacer {
    display: none;
  }
  .slot-card {
    align-items: flex-start;
  }
}
</style>
