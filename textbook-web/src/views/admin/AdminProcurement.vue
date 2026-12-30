<template>
  <div class="procurement-page">
    <el-card shadow="never">
      <el-tabs v-model="activeTab">
        <el-tab-pane label="采购单与验收" name="procurement">
          <div class="stats-grid">
            <div class="stat-card">
              <span>待采购需求</span>
              <strong>{{ pendingDemands.length }}</strong>
            </div>
            <div class="stat-card">
              <span>采购单总数</span>
              <strong>{{ summary.orderCount ?? orders.length }}</strong>
            </div>
            <div class="stat-card">
              <span>已下单</span>
              <strong>{{ summary.placedCount ?? '-' }}</strong>
            </div>
            <div class="stat-card">
              <span>未结行数</span>
              <strong>{{ summary.openLineCount ?? '-' }}</strong>
            </div>
            <div class="stat-card warning">
              <span>欠交行数</span>
              <strong>{{ summary.shortageLineCount ?? '-' }}</strong>
            </div>
            <div class="stat-card danger">
              <span>待模拟退款</span>
              <strong>{{ summary.pendingRefundCount ?? refunds.length }}</strong>
            </div>
          </div>

          <el-alert v-if="summaryError" class="state-alert" type="error" title="采购汇总加载失败" :closable="false" show-icon>
            <div class="alert-body">
              <span>{{ errorMessage(summaryError) }}</span>
              <el-button size="small" type="primary" plain :loading="summaryLoading" @click="loadSummary">重试</el-button>
            </div>
          </el-alert>

          <el-card shadow="never" class="block inner-card">
            <template #header>
              <div class="section-head">
                <div>
                  <div class="section-title">待采购需求</div>
                  <div class="section-tip">来自结算与增补需求；勾选后填写供应商、交期与采购单价生成采购单</div>
                </div>
                <div class="section-actions">
                  <el-button :loading="summaryLoading" @click="loadSummary">刷新需求</el-button>
                  <el-button type="primary" :disabled="!selectedDemands.length" @click="openCreateOrder">
                    生成采购单（已选 {{ selectedDemands.length }}）
                  </el-button>
                </div>
              </div>
            </template>
            <div class="table-wrap">
              <el-table
                ref="pendingTableRef"
                v-loading="summaryLoading"
                :data="pendingDemands"
                border
                stripe
                :row-key="demandKey"
                empty-text="暂无待采购需求"
                @selection-change="onDemandSelection"
              >
                <el-table-column type="selection" width="46" :reserve-selection="false" />
                <el-table-column label="来源" width="96" align="center">
                  <template #default="{ row }">
                    <el-tag :type="row.sourceType === 'SUPPLEMENT' ? 'warning' : 'primary'" size="small">
                      {{ row.sourceType === 'SUPPLEMENT' ? '增补' : '结算' }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="班级 / 课程" min-width="160">
                  <template #default="{ row }">
                    <div class="cell-main">{{ row.courseName || '-' }}</div>
                    <div class="cell-sub">{{ row.className || '-' }}<span v-if="row.batchId"> · 批次 #{{ row.batchId }}</span></div>
                  </template>
                </el-table-column>
                <el-table-column label="教材" min-width="190">
                  <template #default="{ row }">
                    <div class="cell-main">{{ row.itemTitle || '-' }}</div>
                    <div class="cell-sub">ISBN {{ row.isbn || '-' }} · 版次 {{ row.edition || '-' }}</div>
                  </template>
                </el-table-column>
                <el-table-column label="最晚用书日" width="112">
                  <template #default="{ row }">{{ row.latestUseDate || '-' }}</template>
                </el-table-column>
                <el-table-column prop="pendingQty" label="待采购数量" width="105" align="center" />
              </el-table>
            </div>
          </el-card>

          <el-card shadow="never" class="block inner-card">
            <template #header>
              <div class="section-head">
                <div>
                  <div class="section-title">采购单列表</div>
                  <div class="section-tip">采购成本仅代表向供应商采购的支出，不等同于零售价或学生实付</div>
                </div>
                <el-button :loading="ordersLoading" @click="loadOrders">刷新采购单</el-button>
              </div>
            </template>
            <el-form :inline="true" class="filter-form" @submit.prevent>
              <el-form-item label="状态">
                <el-select v-model="orderQuery.status" clearable placeholder="全部状态" style="width: 145px" @change="loadOrders">
                  <el-option label="已下单" value="PLACED" />
                  <el-option label="部分收货" value="PARTIAL" />
                  <el-option label="已收齐" value="RECEIVED" />
                  <el-option label="已关闭" value="CLOSED" />
                </el-select>
              </el-form-item>
              <el-form-item label="关键字">
                <el-input
                  v-model="orderQuery.keyword"
                  clearable
                  placeholder="采购单号 / 供应商"
                  style="width: 220px"
                  @keyup.enter="loadOrders"
                  @clear="loadOrders"
                />
              </el-form-item>
              <el-form-item><el-button type="primary" @click="loadOrders">查询</el-button></el-form-item>
            </el-form>
            <el-alert v-if="ordersError" class="state-alert" type="error" title="采购单加载失败" :closable="false" show-icon>
              <div class="alert-body">
                <span>{{ errorMessage(ordersError) }}</span>
                <el-button size="small" type="primary" plain :loading="ordersLoading" @click="loadOrders">重试</el-button>
              </div>
            </el-alert>
            <div class="table-wrap">
              <el-table v-loading="ordersLoading" :data="orders" border stripe empty-text="暂无采购单">
                <el-table-column label="采购单" min-width="170">
                  <template #default="{ row }">
                    <div class="cell-main">{{ row.orderNo || `#${row.id}` }}</div>
                    <div class="cell-sub">{{ row.supplier || '-' }} · {{ formatDateTime(row.createdAt) }}</div>
                  </template>
                </el-table-column>
                <el-table-column label="状态" width="100" align="center">
                  <template #default="{ row }">
                    <el-tag :type="orderStatusTag(row.status)">{{ row.statusName || orderStatusLabel(row.status) }}</el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="数量 / 行数 / 欠交" width="170" align="center">
                  <template #default="{ row }">
                    {{ row.totalQuantity ?? 0 }} 本 / {{ row.lineCount ?? 0 }} 行 / 欠交 {{ row.shortageQty ?? 0 }}
                  </template>
                </el-table-column>
                <el-table-column label="采购成本" width="120" align="right">
                  <template #default="{ row }"><strong>{{ serverAmount(row.totalCost) }}</strong></template>
                </el-table-column>
                <el-table-column label="备注" min-width="130" show-overflow-tooltip>
                  <template #default="{ row }">{{ row.remark || '-' }}</template>
                </el-table-column>
                <el-table-column label="操作" width="150" fixed="right">
                  <template #default="{ row }">
                    <el-button type="primary" link @click="openDetail(row)">详情</el-button>
                    <el-button type="success" link :disabled="row.status === 'CLOSED'" @click="openDetail(row, true)">登记收货</el-button>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </el-card>

          <el-card shadow="never" class="block inner-card">
            <template #header>
              <div class="section-head">
                <div>
                  <div class="section-title">待模拟退款</div>
                  <div class="section-tip">取消余量选择“模拟退款”后进入此列表；仅演示状态流转，不发生真实资金交易</div>
                </div>
                <el-button :loading="refundsLoading" @click="loadRefunds">刷新退款列表</el-button>
              </div>
            </template>
            <el-alert v-if="refundsError" class="state-alert" type="error" title="待模拟退款加载失败" :closable="false" show-icon>
              <div class="alert-body">
                <span>{{ errorMessage(refundsError) }}</span>
                <el-button size="small" type="primary" plain :loading="refundsLoading" @click="loadRefunds">重试</el-button>
              </div>
            </el-alert>
            <div class="table-wrap">
              <el-table v-loading="refundsLoading" :data="refunds" border stripe empty-text="暂无待模拟退款记录">
                <el-table-column label="学生" width="130">
                  <template #default="{ row }">
                    <div class="cell-main">{{ row.studentName || '-' }}</div>
                    <div class="cell-sub">{{ row.studentNo || '-' }}</div>
                  </template>
                </el-table-column>
                <el-table-column label="教材 / 批次" min-width="190">
                  <template #default="{ row }">
                    <div>{{ row.textbookTitle || '-' }}</div>
                    <div class="cell-sub">{{ row.batchNo || (row.batchId ? `批次 #${row.batchId}` : '-') }}</div>
                  </template>
                </el-table-column>
                <el-table-column label="类型" width="76" align="center">
                  <template #default="{ row }">{{ bookTypeLabel(row.bookType) }}</template>
                </el-table-column>
                <el-table-column label="学生实付" width="100" align="right">
                  <template #default="{ row }">{{ serverAmount(row.payAmount) }}</template>
                </el-table-column>
                <el-table-column label="模拟退款金额" width="120" align="right">
                  <template #default="{ row }"><strong>{{ serverAmount(row.refundAmount) }}</strong></template>
                </el-table-column>
                <el-table-column label="退款备注" min-width="130" show-overflow-tooltip>
                  <template #default="{ row }">{{ row.refundRemark || '-' }}</template>
                </el-table-column>
                <el-table-column label="操作" width="150" fixed="right">
                  <template #default="{ row }">
                    <el-button
                      type="warning"
                      link
                      :loading="refundCompletingId === row.recordId"
                      :disabled="refundCompletingId != null"
                      @click="completeRefund(row)"
                    >确认模拟退款完成</el-button>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </el-card>
        </el-tab-pane>

        <el-tab-pane label="领书预约" name="pickup">
          <el-card shadow="never" class="inner-card">
            <template #header>
              <div class="section-head">
                <div>
                  <div class="section-title">领书时段管理</div>
                  <div class="section-tip">为分次履约批次设置领书地点与时段，查看容量、已约人数与学生名单</div>
                </div>
                <div class="section-actions">
                  <el-button :loading="batchesLoading" @click="loadBatches">刷新批次</el-button>
                  <el-button type="primary" :disabled="!pickupBatchId" @click="openSlotDialog">新建时段</el-button>
                </div>
              </div>
            </template>

            <el-alert v-if="batchesError" class="state-alert" type="error" title="批次加载失败" :closable="false" show-icon>
              <div class="alert-body">
                <span>{{ errorMessage(batchesError) }}</span>
                <el-button size="small" type="primary" plain :loading="batchesLoading" @click="loadBatches">重试</el-button>
              </div>
            </el-alert>
            <el-form label-width="90px" class="pickup-batch-form" @submit.prevent>
              <el-form-item label="选择批次">
                <el-select
                  v-model="pickupBatchId"
                  filterable
                  :loading="batchesLoading"
                  placeholder="请选择征订批次"
                  style="width: min(100%, 480px)"
                  @change="onPickupBatchChange"
                >
                  <el-option
                    v-for="batch in batches"
                    :key="batch.id"
                    :label="`${batch.batchName || batch.batchNo || '批次'}（${batch.batchNo || '#' + batch.id}）${batch.flowMode === 1 ? ' · 分次履约' : ' · 旧整笔'}`"
                    :value="batch.id"
                  />
                </el-select>
              </el-form-item>
            </el-form>

            <el-alert v-if="slotsError" class="state-alert" type="error" title="领书时段加载失败" :closable="false" show-icon>
              <div class="alert-body">
                <span>{{ errorMessage(slotsError) }}</span>
                <el-button size="small" type="primary" plain :loading="slotsLoading" @click="loadSlots">重试</el-button>
              </div>
            </el-alert>

            <div v-loading="slotsLoading" class="slots-wrap">
              <div v-if="slots.length" class="slot-grid">
                <article v-for="slot in slots" :key="slot.id" class="admin-slot-card" :class="{ inactive: slot.active === false || slot.active === 0 }">
                  <div class="admin-slot-head">
                    <div class="slot-location">{{ slot.location || '地点待通知' }}</div>
                    <el-tag :type="slot.active === false || slot.active === 0 ? 'info' : 'success'" size="small">
                      {{ slot.active === false || slot.active === 0 ? '已停用' : '启用中' }}
                    </el-tag>
                  </div>
                  <div class="slot-time">{{ formatDateTime(slot.startTime) }} 至 {{ formatDateTime(slot.endTime) }}</div>
                  <div class="slot-facts">
                    <span>容量 <strong>{{ slot.capacity ?? '-' }}</strong></span>
                    <span>已约 <strong>{{ slot.bookedCount ?? 0 }}</strong></span>
                    <span>剩余 <strong :class="{ zero: slotRemaining(slot) <= 0 }">{{ slotRemaining(slot) }}</strong></span>
                  </div>
                  <div class="slot-students">
                    <div class="slot-students-label">已约学生</div>
                    <div v-if="slotStudentEntries(slot).length" class="student-tags">
                      <el-tag v-for="(entry, idx) in slotStudentEntries(slot)" :key="idx" size="small" effect="plain">{{ entry }}</el-tag>
                    </div>
                    <div v-else class="muted small">暂无学生预约或后端未返回名单</div>
                  </div>
                  <div class="slot-actions">
                    <el-button
                      type="danger"
                      plain
                      size="small"
                      :loading="deletingSlotId === slot.id"
                      :disabled="deletingSlotId != null"
                      @click="removeSlot(slot)"
                    >删除 / 停用</el-button>
                  </div>
                </article>
              </div>
              <el-empty v-else-if="!slotsLoading && !slotsError && pickupBatchId" description="该批次暂未设置领书时段" :image-size="76" />
              <el-empty v-else-if="!slotsLoading && !batchesLoading && !pickupBatchId" description="请先选择批次" :image-size="76" />
            </div>
          </el-card>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <el-dialog v-model="createVisible" title="生成采购单" width="1000px" :close-on-click-modal="false" destroy-on-close>
      <el-alert type="info" :closable="false" show-icon class="state-alert" title="后端会按相同教材 ISBN/版次及交期合并采购行，并保留各来源明细。" />
      <el-form label-width="90px" @submit.prevent>
        <el-form-item label="供应商" required>
          <el-input v-model="createForm.supplier" maxlength="120" placeholder="填写供应商名称" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="createForm.remark" maxlength="255" placeholder="选填" />
        </el-form-item>
      </el-form>
      <div class="table-wrap">
        <el-table :data="createRows" border size="small">
          <el-table-column label="教材" min-width="170">
            <template #default="{ row }">
              <div class="cell-main">{{ row.itemTitle }}</div>
              <div class="cell-sub">ISBN {{ row.isbn || '-' }} · {{ row.edition || '-' }} · {{ row.courseName || '' }} {{ row.className || '' }}</div>
            </template>
          </el-table-column>
          <el-table-column label="待采购" width="78" align="center">
            <template #default="{ row }">{{ row.pendingQty }}</template>
          </el-table-column>
          <el-table-column label="本次数量" width="128">
            <template #default="{ row }">
              <el-input-number v-model="row.quantity" :min="1" :max="Number(row.pendingQty) || 1" :step="1" :precision="0" size="small" controls-position="right" style="width: 108px" />
            </template>
          </el-table-column>
          <el-table-column label="交期" width="155">
            <template #default="{ row }">
              <el-date-picker v-model="row.deliveryDate" type="date" value-format="YYYY-MM-DD" placeholder="选择交期" size="small" style="width: 136px" />
            </template>
          </el-table-column>
          <el-table-column label="采购单价（元）" width="145">
            <template #default="{ row }">
              <el-input-number v-model="row.unitPrice" :min="0" :precision="2" :step="1" size="small" controls-position="right" placeholder="0.00" style="width: 126px" />
            </template>
          </el-table-column>
        </el-table>
      </div>
      <template #footer>
        <el-button :disabled="creatingOrder" @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="creatingOrder" @click="submitCreateOrder">生成采购单</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="detailVisible" :title="detail ? `采购单详情 · ${detail.orderNo || '#' + detail.id}` : '采购单详情'" size="min(980px, 96vw)" destroy-on-close>
      <div v-if="detailError" class="state-alert">
        <el-alert type="error" title="采购单详情加载失败" :closable="false" show-icon>
          <div class="alert-body">
            <span>{{ errorMessage(detailError) }}</span>
            <el-button size="small" type="primary" plain :loading="detailLoading" @click="loadOrderDetail()">重试</el-button>
          </div>
        </el-alert>
      </div>
      <div v-if="detailLoading && !detail" v-loading="true" class="loading-box">正在加载采购单详情…</div>
      <div v-if="detail" v-loading="detailLoading" class="detail-body">
        <el-alert type="info" :closable="false" show-icon class="state-alert" title="金额口径说明" description="采购成本/行成本为向供应商采购的金额，不等同于零售价或学生实付；页面金额均直接展示服务端返回值。" />
        <el-descriptions :column="3" border size="small" class="detail-desc">
          <el-descriptions-item label="采购单号">{{ detail.orderNo || `#${detail.id}` }}</el-descriptions-item>
          <el-descriptions-item label="供应商">{{ detail.supplier || '-' }}</el-descriptions-item>
          <el-descriptions-item label="状态"><el-tag :type="orderStatusTag(detail.status)">{{ detail.statusName || orderStatusLabel(detail.status) }}</el-tag></el-descriptions-item>
          <el-descriptions-item label="采购总数量">{{ detail.totalQuantity ?? '-' }}</el-descriptions-item>
          <el-descriptions-item label="采购总成本"><strong>{{ serverAmount(detail.totalCost) }}</strong></el-descriptions-item>
          <el-descriptions-item label="创建时间">{{ formatDateTime(detail.createdAt) }}</el-descriptions-item>
          <el-descriptions-item label="备注" :span="3">{{ detail.remark || '-' }}</el-descriptions-item>
        </el-descriptions>

        <div class="detail-toolbar">
          <span class="section-title">采购明细</span>
          <el-button type="success" :disabled="detail.status === 'CLOSED' || !detailLines.length" @click="openReceipt">登记收货</el-button>
        </div>

        <div v-if="detailLines.length" class="line-list">
          <article v-for="line in detailLines" :key="line.id" class="line-card">
            <div class="line-head">
              <div>
                <div class="line-title">{{ line.title || '未命名教材' }}</div>
                <div class="cell-sub">ISBN {{ line.isbn || '-' }} · 版次 {{ line.edition || '-' }} · 交期 {{ line.deliveryDate || '-' }}</div>
              </div>
              <el-tag :type="lineStatusTag(line.status)">{{ line.statusName || line.status || '-' }}</el-tag>
            </div>
            <div class="line-metrics">
              <div><span>采购单价</span><strong>{{ serverAmount(line.unitPrice) }}</strong></div>
              <div><span>订购数量</span><strong>{{ line.quantity ?? 0 }}</strong></div>
              <div><span>已合格入库</span><strong>{{ line.qualifiedQty ?? 0 }}</strong></div>
              <div><span>欠交</span><strong :class="{ danger: Number(line.shortageQty) > 0 }">{{ line.shortageQty ?? 0 }}</strong></div>
              <div><span>已取消</span><strong>{{ line.cancelledQty ?? 0 }}</strong></div>
              <div><span>破损</span><strong>{{ line.damagedQty ?? 0 }}</strong></div>
              <div><span>错版</span><strong>{{ line.wrongEditionQty ?? 0 }}</strong></div>
              <div><span>其他拒收</span><strong>{{ line.otherRejectedQty ?? 0 }}</strong></div>
              <div><span>行成本（采购）</span><strong>{{ serverAmount(line.lineCost) }}</strong></div>
            </div>
            <div class="line-sources">
              <div class="sources-title">来源班级 / 需求</div>
              <div v-if="Array.isArray(line.sources) && line.sources.length" class="source-list">
                <div v-for="source in line.sources" :key="source.id ?? `${source.sourceType}-${source.sourceId}-${source.batchId}`" class="source-item">
                  <span class="source-tag">{{ source.sourceType === 'SUPPLEMENT' ? '增补' : '结算' }}</span>
                  <span>{{ source.className || '-' }} · {{ source.sourceLabel || source.sourceCode || `来源 #${source.sourceId}` }}</span>
                  <span class="muted">数量 {{ source.quantity ?? '-' }} · 已收 {{ source.receivedQty ?? 0 }} · 已取消 {{ source.cancelledQty ?? 0 }}</span>
                </div>
              </div>
              <div v-else class="muted small">暂无来源明细</div>
            </div>
            <div class="line-actions">
              <el-button v-if="Number(line.shortageQty) > 0" type="danger" plain size="small" @click="openCancelRemaining(line)">取消余量</el-button>
            </div>
          </article>
        </div>
        <el-empty v-else description="该采购单暂无明细" :image-size="70" />

        <div class="detail-toolbar">
          <span class="section-title">收货记录</span>
          <span class="section-tip">拒收不入库、不冲减欠交；仅合格数量计入已入库</span>
        </div>
        <div v-if="Array.isArray(detail.receipts) && detail.receipts.length" class="receipt-list">
          <div v-for="receipt in detail.receipts" :key="receipt.id ?? receipt.receiptNo" class="receipt-item">
            <div class="receipt-main">
              <div class="cell-main">{{ receipt.receiptNo || `收货单 #${receipt.id}` }}</div>
              <div class="cell-sub">{{ formatDateTime(receipt.createdAt) }} · {{ receipt.remark || '无备注' }}</div>
            </div>
            <div class="receipt-counts">
              实到 {{ receipt.actualQty ?? 0 }} · 合格 {{ receipt.qualifiedQty ?? 0 }} · 破损 {{ receipt.damagedQty ?? 0 }} · 错版 {{ receipt.wrongEditionQty ?? 0 }} · 其他 {{ receipt.otherRejectedQty ?? 0 }}
            </div>
          </div>
        </div>
        <div v-else class="muted small empty-line">暂无收货记录</div>
      </div>
      <template #footer>
        <el-button @click="detailVisible = false">关闭</el-button>
      </template>
    </el-drawer>

    <el-dialog v-model="receiptVisible" title="登记收货" width="1120px" :close-on-click-modal="false" destroy-on-close>
      <el-alert type="info" :closable="false" show-icon class="state-alert" title="仅“本次合格”会入库；破损、错版、其他拒收不入库且不冲减欠交。">
        <div>重试将沿用同一幂等请求号：<strong>{{ receiptForm.requestNo }}</strong></div>
      </el-alert>
      <el-alert v-if="receiptError" class="state-alert" type="error" title="本次收货未确认成功" :closable="false" show-icon>
        <div>{{ receiptError }}。内容相同时可直接重试。需要另登记一批时，请先核对已入库数量。</div>
        <el-button size="small" :disabled="receiptSubmitting" @click="reviewReceipts">返回核对收货记录</el-button>
      </el-alert>
      <el-form label-width="80px" @submit.prevent>
        <el-form-item label="备注">
          <el-input v-model="receiptForm.remark" maxlength="255" placeholder="选填，如送货单号或验收说明" />
        </el-form-item>
      </el-form>
      <div class="table-wrap">
        <el-table :data="receiptRows" border size="small">
          <el-table-column label="教材 / 剩余可收" min-width="155">
            <template #default="{ row }">
              <div class="cell-main">{{ row.title }}</div>
              <div class="cell-sub">剩余可收 {{ row.remainingBefore }} 本</div>
            </template>
          </el-table-column>
          <el-table-column label="本次合格" width="112">
            <template #default="{ row }">
              <el-input-number v-model="receiptInputs[row.lineId].qualifiedQty" :min="0" :max="999999" :precision="0" :step="1" size="small" controls-position="right" style="width: 96px" />
            </template>
          </el-table-column>
          <el-table-column label="破损" width="104">
            <template #default="{ row }">
              <el-input-number v-model="receiptInputs[row.lineId].damagedQty" :min="0" :max="999999" :precision="0" :step="1" size="small" controls-position="right" style="width: 88px" />
            </template>
          </el-table-column>
          <el-table-column label="错版" width="104">
            <template #default="{ row }">
              <el-input-number v-model="receiptInputs[row.lineId].wrongEditionQty" :min="0" :max="999999" :precision="0" :step="1" size="small" controls-position="right" style="width: 88px" />
            </template>
          </el-table-column>
          <el-table-column label="其他拒收" width="108">
            <template #default="{ row }">
              <el-input-number v-model="receiptInputs[row.lineId].otherRejectedQty" :min="0" :max="999999" :precision="0" :step="1" size="small" controls-position="right" style="width: 92px" />
            </template>
          </el-table-column>
          <el-table-column label="本次实到" width="82" align="center">
            <template #default="{ row }">{{ row.actualQty }}</template>
          </el-table-column>
          <el-table-column label="后续欠交" width="88" align="center">
            <template #default="{ row }">
              <span :class="{ danger: row.laterShortage > 0 }">{{ row.laterShortage }}</span>
            </template>
          </el-table-column>
          <el-table-column label="校验" min-width="120">
            <template #default="{ row }">
              <span v-if="row.valid" class="muted small">-</span>
              <span v-else class="row-error">{{ row.errors.join('；') }}</span>
            </template>
          </el-table-column>
        </el-table>
      </div>
      <div class="receipt-summary">
        本次实到合计 <strong>{{ receiptValidation.totalActual }}</strong> 本，其中合格 <strong>{{ receiptValidation.totalQualified }}</strong> 本，拒收 <strong>{{ receiptValidation.totalActual - receiptValidation.totalQualified }}</strong> 本
      </div>
      <template #footer>
        <el-button :disabled="receiptSubmitting" @click="receiptVisible = false">取消</el-button>
        <el-button type="primary" :loading="receiptSubmitting" @click="submitReceipt">提交收货登记</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="cancelVisible" title="取消余量" width="560px" :close-on-click-modal="false" destroy-on-close>
      <el-alert
        v-if="cancelTarget"
        type="warning"
        :closable="false"
        show-icon
        class="state-alert"
        :title="`${cancelTarget.line.title || '教材'} · 当前欠交 ${cancelTarget.line.shortageQty} 本`"
        description="取消的是尚未到货的欠交余量；拒收不入库、不冲减欠交。重新采购会回到待采购需求；模拟退款仅在订单中演示退款跟进。"
      />
      <el-form label-width="90px" @submit.prevent>
        <el-form-item label="处置方式" required>
          <el-radio-group v-model="cancelForm.disposition">
            <el-radio value="REORDER">重新采购</el-radio>
            <el-radio value="REFUND">模拟退款</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="取消原因" required>
          <el-input v-model="cancelForm.reason" type="textarea" :rows="4" maxlength="500" show-word-limit placeholder="必填，请说明取消余量的原因" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="cancelSubmitting" @click="cancelVisible = false">返回</el-button>
        <el-button type="danger" :loading="cancelSubmitting" @click="submitCancelRemaining">确认取消余量</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="slotDialogVisible" title="新建领书时段" width="560px" :close-on-click-modal="false" destroy-on-close>
      <el-form label-width="90px" @submit.prevent>
        <el-form-item label="所属批次">
          <span>{{ pickupBatchLabel || (pickupBatchId ? `批次 #${pickupBatchId}` : '-') }}</span>
        </el-form-item>
        <el-form-item label="领书地点" required>
          <el-input v-model="slotForm.location" maxlength="120" placeholder="如 教材科一楼大厅" />
        </el-form-item>
        <el-form-item label="开始时间" required>
          <el-date-picker v-model="slotForm.startTime" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" format="YYYY-MM-DD HH:mm:ss" placeholder="选择开始时间" style="width: 100%" />
        </el-form-item>
        <el-form-item label="结束时间" required>
          <el-date-picker v-model="slotForm.endTime" type="datetime" value-format="YYYY-MM-DDTHH:mm:ss" format="YYYY-MM-DD HH:mm:ss" placeholder="选择结束时间" style="width: 100%" />
        </el-form-item>
        <el-form-item label="容量" required>
          <el-input-number v-model="slotForm.capacity" :min="1" :max="10000" :precision="0" :step="1" controls-position="right" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button :disabled="slotSubmitting" @click="slotDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="slotSubmitting" @click="submitSlot">创建时段</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/utils/request'
import { errorText } from '@/utils/loadErrors'
import {
  bookTypeLabel,
  extractList,
  formatDateTime,
  prepareReceiptRows,
  serverAmount,
  validateReceiptLines
} from '@/utils/phase2'

const route = useRoute()
const activeTab = ref(route.query.batchId != null && route.query.batchId !== '' ? 'pickup' : 'procurement')

function errorMessage(err) {
  return errorText(err) || '请稍后重试'
}

// ---------- 采购概览与列表 ----------
const summary = ref({ pendingDemands: [], orderCount: 0, placedCount: 0, openLineCount: 0, shortageLineCount: 0, pendingRefundCount: 0 })
const summaryLoading = ref(false)
const summaryError = ref(null)
const pendingDemands = computed(() => Array.isArray(summary.value?.pendingDemands) ? summary.value.pendingDemands : [])

const orders = ref([])
const ordersLoading = ref(false)
const ordersError = ref(null)
const orderQuery = reactive({ status: '', keyword: '' })

const refunds = ref([])
const refundsLoading = ref(false)
const refundsError = ref(null)
const refundCompletingId = ref(null)

const pendingTableRef = ref()
const selectedDemands = ref([])

function demandKey(row) {
  return `${row?.sourceType || ''}:${row?.sourceId ?? ''}:${row?.settlementId ?? row?.supplementOrderId ?? ''}`
}

function onDemandSelection(rows) {
  selectedDemands.value = Array.isArray(rows) ? rows : []
}

function orderStatusLabel(status) {
  return { PLACED: '已下单', PARTIAL: '部分收货', RECEIVED: '已收齐', CLOSED: '已关闭' }[status] || status || '-'
}

function orderStatusTag(status) {
  return { PLACED: 'primary', PARTIAL: 'warning', RECEIVED: 'success', CLOSED: 'info' }[status] || 'info'
}

function lineStatusTag(status) {
  const text = String(status || '').toUpperCase()
  if (['RECEIVED', 'CLOSED', 'COMPLETED', 'DONE'].includes(text) || String(status || '').includes('完成') || String(status || '').includes('收齐')) return 'success'
  if (['PARTIAL', 'PARTIAL_RECEIVED'].includes(text) || String(status || '').includes('部分')) return 'warning'
  return 'primary'
}

async function loadSummary() {
  summaryLoading.value = true
  try {
    const data = await request.get('/admin/procurement/summary')
    summary.value = {
      pendingDemands: Array.isArray(data?.pendingDemands) ? data.pendingDemands : [],
      orderCount: data?.orderCount ?? 0,
      placedCount: data?.placedCount ?? 0,
      openLineCount: data?.openLineCount ?? 0,
      shortageLineCount: data?.shortageLineCount ?? 0,
      pendingRefundCount: data?.pendingRefundCount ?? 0
    }
    summaryError.value = null
    selectedDemands.value = []
    await nextTick()
    pendingTableRef.value?.clearSelection()
  } catch (err) {
    summaryError.value = err || new Error('加载采购汇总失败')
  } finally {
    summaryLoading.value = false
  }
}

async function loadOrders() {
  ordersLoading.value = true
  try {
    const data = await request.get('/admin/procurement/orders', {
      params: {
        status: orderQuery.status || undefined,
        keyword: orderQuery.keyword?.trim() || undefined
      }
    })
    orders.value = extractList(data)
    ordersError.value = null
  } catch (err) {
    ordersError.value = err || new Error('加载采购单失败')
  } finally {
    ordersLoading.value = false
  }
}

async function loadRefunds() {
  refundsLoading.value = true
  try {
    const data = await request.get('/admin/procurement/refunds')
    refunds.value = extractList(data)
    refundsError.value = null
  } catch (err) {
    refundsError.value = err || new Error('加载待模拟退款失败')
  } finally {
    refundsLoading.value = false
  }
}

async function completeRefund(row) {
  if (!row || row.recordId == null || refundCompletingId.value != null) return
  try {
    await ElMessageBox.confirm(
      `确认已向 ${row.studentName || '学生'} 完成模拟退款 ${serverAmount(row.refundAmount ?? row.payAmount)} 吗？该操作仅用于流程演示，不会发生真实资金交易。`,
      '完成模拟退款',
      { confirmButtonText: '确认已完成', cancelButtonText: '取消', type: 'warning' }
    )
  } catch {
    return
  }
  refundCompletingId.value = row.recordId
  try {
    await request.post(`/admin/procurement/refunds/${row.recordId}/complete`)
    ElMessage.success('已登记模拟退款完成')
    await Promise.all([loadRefunds(), loadSummary(), loadOrders()])
    if (detailVisible.value) await loadOrderDetail()
  } catch {
    // 请求拦截器已提示错误
  } finally {
    refundCompletingId.value = null
  }
}

// ---------- 生成采购单 ----------
const createVisible = ref(false)
const creatingOrder = ref(false)
const createRows = ref([])
const createForm = reactive({ supplier: '', remark: '' })

function openCreateOrder() {
  if (!selectedDemands.value.length) {
    ElMessage.warning('请先勾选待采购需求')
    return
  }
  createForm.supplier = ''
  createForm.remark = ''
  createRows.value = selectedDemands.value.map(demand => ({
    ...demand,
    quantity: Math.max(1, Number(demand.pendingQty) || 1),
    deliveryDate: '',
    unitPrice: null
  }))
  createVisible.value = true
}

async function submitCreateOrder() {
  if (creatingOrder.value) return
  if (!createForm.supplier.trim()) return ElMessage.warning('请填写供应商')
  if (!createRows.value.length) return ElMessage.warning('请至少选择一条待采购需求')
  for (let i = 0; i < createRows.value.length; i += 1) {
    const row = createRows.value[i]
    const label = `第 ${i + 1} 行`
    if (!Number.isInteger(Number(row.quantity)) || Number(row.quantity) < 1 || Number(row.quantity) > Number(row.pendingQty)) {
      return ElMessage.warning(`${label}本次数量须为 1 到 ${row.pendingQty} 的整数`)
    }
    if (!row.deliveryDate) return ElMessage.warning(`${label}请选择交期`)
    if (row.unitPrice == null || !Number.isFinite(Number(row.unitPrice)) || Number(row.unitPrice) < 0) {
      return ElMessage.warning(`${label}请填写不小于 0 的采购单价`)
    }
  }
  const payload = {
    supplier: createForm.supplier.trim(),
    remark: createForm.remark.trim() || null,
    items: createRows.value.map(row => ({
      sourceType: row.sourceType,
      sourceId: row.sourceId,
      quantity: Number(row.quantity),
      deliveryDate: row.deliveryDate,
      unitPrice: Number(row.unitPrice)
    }))
  }
  creatingOrder.value = true
  try {
    const res = await request.post('/admin/procurement/orders', payload)
    ElMessage.success(`采购单${res?.orderNo ? ' ' + res.orderNo : ''}已生成`)
    createVisible.value = false
    pendingTableRef.value?.clearSelection()
    selectedDemands.value = []
    await Promise.all([loadSummary(), loadOrders()])
    if (res?.id != null) await openDetail(res)
  } catch {
    // 请求拦截器已提示错误，保留表单
  } finally {
    creatingOrder.value = false
  }
}

// ---------- 采购单详情 ----------
const detailVisible = ref(false)
const detailLoading = ref(false)
const detailError = ref(null)
const detail = ref(null)
const detailId = ref(null)
const detailLines = computed(() => Array.isArray(detail.value?.lines) ? detail.value.lines : [])

async function openDetail(row, openReceiptAfter = false) {
  if (!row?.id) return
  detailId.value = row.id
  detail.value = null
  detailError.value = null
  detailVisible.value = true
  const ok = await loadOrderDetail(row.id)
  if (ok && openReceiptAfter) openReceipt()
}

async function loadOrderDetail(id = detailId.value) {
  if (id == null) return false
  detailLoading.value = true
  detailError.value = null
  try {
    const data = await request.get(`/admin/procurement/orders/${id}`)
    detail.value = data && typeof data === 'object' ? data : null
    if (detail.value) {
      if (!Array.isArray(detail.value.lines)) detail.value.lines = []
      if (!Array.isArray(detail.value.receipts)) detail.value.receipts = []
    }
    return true
  } catch (err) {
    detailError.value = err || new Error('加载采购单详情失败')
    return false
  } finally {
    detailLoading.value = false
  }
}

async function refreshAfterStockChange() {
  await Promise.all([loadOrderDetail(), loadOrders(), loadSummary()])
}

// ---------- 登记收货（幂等 requestNo） ----------
const receiptVisible = ref(false)
const receiptSubmitting = ref(false)
const receiptError = ref(null)
const receiptInputs = ref({})
const receiptForm = reactive({ orderId: null, requestNo: '', remark: '' })

function newRequestNo() {
  if (globalThis.crypto && typeof globalThis.crypto.randomUUID === 'function') {
    return globalThis.crypto.randomUUID()
  }
  return `${Date.now()}-${Math.random().toString(36).slice(2, 10)}`
}

function blankReceiptRow(lineId) {
  return { lineId, qualifiedQty: 0, damagedQty: 0, wrongEditionQty: 0, otherRejectedQty: 0, remark: '' }
}

function resetReceiptSession() {
  receiptForm.orderId = null
  receiptForm.requestNo = ''
  receiptForm.remark = ''
  receiptInputs.value = {}
  receiptError.value = null
}

async function reviewReceipts() {
  receiptVisible.value = false
  resetReceiptSession()
  await refreshAfterStockChange()
}

function openReceipt() {
  const id = detail.value?.id ?? detailId.value
  if (id == null) return
  if (receiptForm.orderId !== id || !receiptForm.requestNo) {
    resetReceiptSession()
    receiptForm.orderId = id
    receiptForm.requestNo = newRequestNo()
    const next = {}
    for (const line of detailLines.value) next[line.id] = blankReceiptRow(line.id)
    receiptInputs.value = next
  } else {
    const previous = receiptInputs.value || {}
    const next = {}
    for (const line of detailLines.value) {
      next[line.id] = previous[line.id] ? { ...previous[line.id], lineId: line.id } : blankReceiptRow(line.id)
    }
    receiptInputs.value = next
    receiptError.value = null
  }
  receiptVisible.value = true
}

const receiptRows = computed(() => prepareReceiptRows(detailLines.value, receiptInputs.value))
const receiptValidation = computed(() => validateReceiptLines(detailLines.value, receiptInputs.value))

async function submitReceipt() {
  if (receiptSubmitting.value) return
  const validation = receiptValidation.value
  if (!validation.valid) {
    ElMessage.warning(validation.errors[0] || '请检查本次收货数量')
    return
  }
  const id = receiptForm.orderId ?? detail.value?.id
  if (id == null) return
  const body = {
    requestNo: receiptForm.requestNo,
    remark: receiptForm.remark.trim() || null,
    lines: validation.nonZeroRows.map(row => ({
      lineId: row.lineId,
      qualifiedQty: row.qualifiedQty,
      damagedQty: row.damagedQty,
      wrongEditionQty: row.wrongEditionQty,
      otherRejectedQty: row.otherRejectedQty,
      remark: row.remark.trim() || null
    }))
  }
  receiptSubmitting.value = true
  receiptError.value = null
  try {
    const res = await request.post(`/admin/procurement/orders/${id}/receipts`, body)
    if (res?.duplicate) {
      ElMessage.info('本次已登记，不会重复入库')
    } else {
      ElMessage.success(`收货登记成功${res?.receiptNo ? '，收货单 ' + res.receiptNo : ''}`)
    }
    resetReceiptSession()
    receiptVisible.value = false
    await refreshAfterStockChange()
  } catch (err) {
    receiptError.value = errorText(err) || '登记收货失败，请稍后重试'
    // 保留 requestNo 与全部输入，允许使用同一幂等号安全重试。
  } finally {
    receiptSubmitting.value = false
  }
}

// ---------- 取消余量 ----------
const cancelVisible = ref(false)
const cancelSubmitting = ref(false)
const cancelTarget = ref(null)
const cancelForm = reactive({ reason: '', disposition: 'REORDER' })

function openCancelRemaining(line) {
  cancelTarget.value = { line, orderId: detail.value?.id ?? detailId.value }
  cancelForm.reason = ''
  cancelForm.disposition = 'REORDER'
  cancelVisible.value = true
}

async function submitCancelRemaining() {
  if (cancelSubmitting.value || !cancelTarget.value?.line?.id) return
  const reason = cancelForm.reason.trim()
  if (!reason) return ElMessage.warning('请填写取消余量原因')
  if (!['REORDER', 'REFUND'].includes(cancelForm.disposition)) return ElMessage.warning('请选择处置方式')
  cancelSubmitting.value = true
  try {
    await request.post(`/admin/procurement/lines/${cancelTarget.value.line.id}/cancel-remaining`, {
      reason,
      disposition: cancelForm.disposition
    })
    ElMessage.success(cancelForm.disposition === 'REFUND' ? '已取消余量，已进入模拟退款跟进' : '已取消余量，已重新回到待采购需求')
    cancelVisible.value = false
    await refreshAfterStockChange()
    if (cancelForm.disposition === 'REFUND') await loadRefunds()
  } catch {
    // 请求拦截器已提示错误，保留表单供修正
  } finally {
    cancelSubmitting.value = false
  }
}

// ---------- 领书预约 ----------
const batches = ref([])
const batchesLoading = ref(false)
const batchesError = ref(null)
const pickupBatchId = ref(null)
const slots = ref([])
const slotsLoading = ref(false)
const slotsError = ref(null)
const deletingSlotId = ref(null)
const slotDialogVisible = ref(false)
const slotSubmitting = ref(false)
const slotForm = reactive({ location: '', startTime: '', endTime: '', capacity: 20 })

const pickupBatchLabel = computed(() => {
  const batch = batches.value.find(item => String(item.id) === String(pickupBatchId.value))
  return batch ? `${batch.batchName || batch.batchNo || '批次'}（${batch.batchNo || '#' + batch.id}）` : ''
})

function slotRemaining(slot) {
  if (slot?.remaining != null && Number.isFinite(Number(slot.remaining))) return Math.max(0, Number(slot.remaining))
  return Math.max(0, (Number(slot?.capacity) || 0) - (Number(slot?.bookedCount) || 0))
}

function slotStudentEntries(slot) {
  const raw = Array.isArray(slot?.bookings) ? slot.bookings : (Array.isArray(slot?.students) ? slot.students : [])
  return raw.map((entry) => {
    if (entry == null) return ''
    if (typeof entry === 'string' || typeof entry === 'number') return String(entry)
    const name = entry.studentName || entry.realName || entry.name || entry.studentUsername || entry.username || '学生'
    const rawStatus = entry.statusName || entry.status || ''
    const status = { BOOKED: '已预约', COMPLETED: '已领取', CANCELLED: '已取消', CANCELED: '已取消' }[String(rawStatus).toUpperCase()] || rawStatus
    return status ? `${name}（${status}）` : String(name)
  }).filter(Boolean)
}

async function loadBatches() {
  batchesLoading.value = true
  try {
    const data = await request.get('/admin/order-batches', { params: { page: 1, size: 100 } })
    const rows = extractList(data)
    batches.value = [...rows].sort((a, b) => (b?.flowMode === 1 ? 1 : 0) - (a?.flowMode === 1 ? 1 : 0))
    batchesError.value = null
    const queryBatch = route.query.batchId
    if (queryBatch != null && queryBatch !== '') {
      pickupBatchId.value = /^\d+$/.test(String(queryBatch)) ? Number(queryBatch) : String(queryBatch)
    }
    if (pickupBatchId.value == null) {
      const preferred = batches.value.find(item => item.flowMode === 1) || batches.value[0]
      if (preferred) pickupBatchId.value = preferred.id
    }
    if (pickupBatchId.value != null) await loadSlots()
  } catch (err) {
    batchesError.value = err || new Error('加载批次失败')
  } finally {
    batchesLoading.value = false
  }
}

async function loadSlots() {
  if (pickupBatchId.value == null) {
    slots.value = []
    return
  }
  slotsLoading.value = true
  try {
    const data = await request.get('/admin/pickup/slots', { params: { batchId: pickupBatchId.value } })
    slots.value = Array.isArray(data) ? data : (Array.isArray(data?.slots) ? data.slots : extractList(data))
    slotsError.value = null
  } catch (err) {
    slotsError.value = err || new Error('加载领书时段失败')
  } finally {
    slotsLoading.value = false
  }
}

function onPickupBatchChange() {
  slots.value = []
  loadSlots()
}

function openSlotDialog() {
  if (pickupBatchId.value == null) return ElMessage.warning('请先选择批次')
  slotForm.location = ''
  slotForm.startTime = ''
  slotForm.endTime = ''
  slotForm.capacity = 20
  slotDialogVisible.value = true
}

async function submitSlot() {
  if (slotSubmitting.value) return
  if (pickupBatchId.value == null) return ElMessage.warning('请先选择批次')
  if (!slotForm.location.trim()) return ElMessage.warning('请填写领书地点')
  if (!slotForm.startTime || !slotForm.endTime) return ElMessage.warning('请选择开始和结束时间')
  if (Date.parse(slotForm.endTime) <= Date.parse(slotForm.startTime)) return ElMessage.warning('结束时间必须晚于开始时间')
  if (!Number.isInteger(Number(slotForm.capacity)) || Number(slotForm.capacity) < 1) return ElMessage.warning('容量必须为正整数')
  slotSubmitting.value = true
  try {
    await request.post('/admin/pickup/slots', {
      batchId: pickupBatchId.value,
      location: slotForm.location.trim(),
      startTime: slotForm.startTime,
      endTime: slotForm.endTime,
      capacity: Number(slotForm.capacity)
    })
    ElMessage.success('领书时段已创建')
    slotDialogVisible.value = false
    await loadSlots()
  } catch {
    // 请求拦截器已提示错误
  } finally {
    slotSubmitting.value = false
  }
}

async function removeSlot(slot) {
  if (!slot?.id || deletingSlotId.value != null) return
  try {
    await ElMessageBox.confirm(`确定删除/停用 ${slot.location || '该时段'}（${formatDateTime(slot.startTime)}）吗？`, '删除 / 停用时段', {
      confirmButtonText: '确认删除/停用', cancelButtonText: '取消', type: 'warning'
    })
  } catch {
    return
  }
  deletingSlotId.value = slot.id
  try {
    await request.delete(`/admin/pickup/slots/${slot.id}`)
    ElMessage.success('时段已删除或停用')
    await loadSlots()
  } catch {
    // 请求拦截器已提示错误
  } finally {
    deletingSlotId.value = null
  }
}

onMounted(() => {
  Promise.all([loadSummary(), loadOrders(), loadRefunds()])
  if (activeTab.value === 'pickup') loadBatches()
})
</script>

<style scoped>
.procurement-page {
  max-width: 1360px;
}
.stats-grid {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: 10px;
  margin-bottom: 14px;
}
.stat-card {
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  padding: 11px 12px;
  background: #fafcff;
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}
.stat-card span {
  color: #909399;
  font-size: 12px;
}
.stat-card strong {
  color: #303133;
  font-size: 22px;
  line-height: 28px;
}
.stat-card.warning strong {
  color: #e6a23c;
}
.stat-card.danger strong {
  color: #f56c6c;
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
  margin-bottom: 16px;
}
.inner-card {
  margin-top: 14px;
}
.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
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
.section-actions {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
.section-actions .el-button + .el-button {
  margin-left: 0;
}
.filter-form {
  margin-bottom: 4px;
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
}
.small {
  font-size: 12px;
  line-height: 19px;
}
.danger {
  color: #f56c6c;
}
.loading-box {
  min-height: 140px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #909399;
}
.detail-body {
  padding-bottom: 14px;
}
.detail-desc {
  margin-bottom: 14px;
}
.detail-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  margin: 14px 0 9px;
}
.line-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.line-card {
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  padding: 12px;
  background: #ffffff;
}
.line-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
}
.line-title {
  color: #303133;
  font-weight: 600;
  line-height: 22px;
}
.line-metrics {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 8px;
  padding: 9px 10px;
  margin: 10px 0;
  background: #fafcff;
  border: 1px solid #edf2f8;
  border-radius: 6px;
}
.line-metrics div {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}
.line-metrics span {
  color: #909399;
  font-size: 11px;
}
.line-metrics strong {
  color: #303133;
  font-size: 13px;
}
.line-metrics strong.danger {
  color: #f56c6c;
}
.line-sources {
  margin: 8px 0;
}
.sources-title {
  color: #606266;
  font-weight: 500;
  font-size: 13px;
  margin-bottom: 4px;
}
.source-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.source-item {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  align-items: center;
  font-size: 12px;
  color: #606266;
  line-height: 19px;
}
.source-tag {
  color: #409eff;
  font-weight: 500;
}
.line-actions {
  display: flex;
  justify-content: flex-end;
}
.receipt-list {
  display: flex;
  flex-direction: column;
  gap: 7px;
}
.receipt-item {
  display: flex;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  padding: 9px 11px;
  border: 1px solid #ebeef5;
  border-radius: 6px;
  background: #fafafa;
}
.receipt-counts {
  color: #606266;
  font-size: 12px;
  line-height: 22px;
}
.empty-line {
  padding: 4px 0 8px;
}
.receipt-summary {
  margin-top: 10px;
  color: #606266;
  font-size: 13px;
}
.receipt-summary strong {
  color: #409eff;
}
.row-error {
  color: #f56c6c;
  font-size: 12px;
  line-height: 18px;
}
.pickup-batch-form {
  margin-bottom: 6px;
}
.slots-wrap {
  min-height: 120px;
}
.slot-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(300px, 1fr));
  gap: 12px;
}
.admin-slot-card {
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  padding: 13px;
  background: #ffffff;
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
}
.admin-slot-card.inactive {
  background: #fafafa;
  opacity: 0.85;
}
.admin-slot-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
}
.slot-location {
  color: #303133;
  font-weight: 600;
  font-size: 15px;
  line-height: 22px;
}
.slot-time {
  color: #606266;
  font-size: 13px;
  line-height: 21px;
}
.slot-facts {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
  color: #909399;
  font-size: 12px;
}
.slot-facts strong {
  color: #303133;
}
.slot-facts strong.zero {
  color: #f56c6c;
}
.slot-students-label {
  color: #606266;
  font-size: 12px;
  font-weight: 500;
  margin-bottom: 4px;
}
.student-tags {
  display: flex;
  gap: 5px;
  flex-wrap: wrap;
}
.slot-actions {
  display: flex;
  justify-content: flex-end;
  margin-top: 2px;
}
@media (max-width: 900px) {
  .stats-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
  .line-metrics {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}
@media (max-width: 768px) {
  .stats-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .line-metrics {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .section-actions {
    width: 100%;
  }
}
</style>
