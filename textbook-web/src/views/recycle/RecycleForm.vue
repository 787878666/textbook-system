<template>
  <el-dialog v-model="visible" :title="orderId ? '修改回收申请' : admin ? '代登记回收' : '申请旧书回收'"
    width="810px" class="inventory-dialog" :close-on-click-modal="false" :show-close="!committing"
    :before-close="beforeClose" destroy-on-close>
    <el-form label-width="82px" @submit.prevent>
      <el-form-item v-if="admin" label="交书学生" required>
        <el-select v-model="studentId" placeholder="输入学号或姓名搜索" filterable remote clearable
          :remote-method="searchStudents" :disabled="!!orderId" :loading="findingStudent" @change="invalidateConflicts">
          <el-option v-for="s in students" :key="s.id" :value="s.id" :label="s.username + ' · ' + s.realName"
            :disabled="s.status === 0">
            {{ s.username }} · {{ s.realName }}　{{ s.className }} {{ s.status === 0 ? '（禁用）' : '' }}
          </el-option>
        </el-select>
      </el-form-item>
      <el-form-item label="添加教材" required>
        <el-select v-model="selected" placeholder="按书名、ISBN、作者或出版社搜索" filterable remote clearable
          :loading="findingBook" :remote-method="searchBooks" @visible-change="v => v && searchBooks('')" @change="addBook">
          <el-option v-for="b in books" :key="b.id" :value="b.id" :label="b.title"
            :disabled="items.some(i => i.textbookId === b.id)">
            {{ b.title }} {{ b.edition }} · {{ b.isbn }} · {{ money(b.recyclePrice) }} / 本 {{ b.status === 0 ? '（停用可回收）' : '' }}
          </el-option>
        </el-select>
        <div class="muted">在用和停用教材均可申请，回收单价为新书价的 50%。请按实物核对 ISBN 和版次。</div>
      </el-form-item>
    </el-form>
    <el-alert v-if="conflicts.length" type="warning" :closable="false" show-icon class="conflict-alert">
      <template #title>以下教材已有待验收申请，请修改原申请或移除对应教材后再提交</template>
      <div class="conflict-list">
        <div v-for="item in conflicts" :key="item.orderId + '-' + item.textbookId" class="conflict-item">
          <div class="conflict-book">
            <strong>《{{ item.title }}》</strong>
            <span class="muted">{{ item.isbn }} {{ item.edition }}</span>
          </div>
          <div class="conflict-order">
            <span>待验收原单 {{ item.orderNo }}</span>
            <el-button type="primary" link :loading="openingOrderId === item.orderId"
              :disabled="openingOrderId !== null && openingOrderId !== item.orderId"
              :aria-label="'查看《' + item.title + '》的原单 ' + item.orderNo" @click="viewOriginal(item)">查看原单</el-button>
          </div>
        </div>
      </div>
    </el-alert>
    <el-table :data="items" border max-height="340" empty-text="请先搜索并添加要回收的教材">
      <el-table-column label="教材 / ISBN" min-width="205">
        <template #default="{row}">{{ row.title }}<div class="muted">{{ row.isbn }} {{ row.edition }}</div></template>
      </el-table-column>
      <el-table-column label="回收单价" width="104" align="right">
        <template #default="{row}">{{ money(row.recyclePrice) }}</template>
      </el-table-column>
      <el-table-column label="申请数量" width="148" align="center">
        <template #default="{row}">
          <el-input-number v-model="row.quantity" :min="1" :max="1000" step-strictly style="width:100%;max-width:118px"
            :aria-label="row.title+'申请数量'" @change="invalidateConflicts" />
        </template>
      </el-table-column>
      <el-table-column label="小计" width="118" align="right">
        <template #default="{row}">{{ money(subtotal(row) / 100) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="70" align="center">
        <template #default="{$index}"><el-button link type="danger" @click="removeBook($index)">移除</el-button></template>
      </el-table-column>
    </el-table>
    <div class="summary-line">{{ items.length }} 种 · 共 {{ count }} 本　预计回收 <strong class="amount">{{ money(amount) }}</strong></div>
    <template #footer>
      <el-button :disabled="committing" @click="cancel">取消</el-button>
      <el-button type="primary" :loading="saving" :disabled="committing || !items.length || (admin && !studentId)" @click="submit">
        {{ orderId ? '保存修改' : '提交申请' }}
      </el-button>
    </template>
  </el-dialog>
  <RecycleDetail ref="originalDetail" />
</template>

<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import request from '@/utils/request'
import { money } from '../inventory/common'
import RecycleDetail from './RecycleDetail.vue'

const props = defineProps({ admin: Boolean, endpoint: String })
const emit = defineEmits(['saved'])
const visible = ref(false)
const saving = ref(false)
const committing = ref(false)
const orderId = ref()
const studentId = ref()
const students = ref([])
const items = ref([])
const books = ref([])
const selected = ref()
const findingBook = ref(false)
const findingStudent = ref(false)
const conflicts = ref([])
const openingOrderId = ref(null)
const originalDetail = ref()
const subtotal = row => Math.round(row.recyclePrice * 100) * (row.quantity || 0)
const amount = computed(() => items.value.reduce((sum, row) => sum + subtotal(row), 0) / 100)
const count = computed(() => items.value.reduce((sum, row) => sum + (row.quantity || 0), 0))
let bookSeq = 0
let studentSeq = 0
let conflictSeq = 0
let detailSeq = 0
let formSeq = 0
let submitSeq = 0

async function searchStudents(keyword) {
  const seq = ++studentSeq
  findingStudent.value = true
  try {
    const page = await request.get('/admin/users', { params: { role: 'STUDENT', keyword, size: 50 } })
    if (seq === studentSeq) students.value = page.list
  } catch {
    if (seq === studentSeq) students.value = []
  } finally {
    if (seq === studentSeq) findingStudent.value = false
  }
}

async function searchBooks(keyword) {
  const seq = ++bookSeq
  findingBook.value = true
  try {
    const data = await request.get(props.endpoint + '/books', { params: { keyword } })
    if (seq === bookSeq) books.value = data
  } catch {
    if (seq === bookSeq) books.value = []
  } finally {
    if (seq === bookSeq) findingBook.value = false
  }
}

function invalidateConflicts() {
  ++conflictSeq
  conflicts.value = []
}

function invalidateAsync() {
  ++formSeq
  ++submitSeq
  ++conflictSeq
  ++detailSeq
  conflicts.value = []
  openingOrderId.value = null
  saving.value = false
  committing.value = false
}

function cancel() {
  if (committing.value) return
  invalidateAsync()
  visible.value = false
}

function beforeClose(done) {
  if (committing.value) return
  invalidateAsync()
  done()
}

watch(visible, value => {
  if (!value) invalidateAsync()
}, { flush: 'sync' })

onBeforeUnmount(() => {
  ++formSeq
  ++submitSeq
  ++conflictSeq
  ++detailSeq
})

function addBook(id) {
  const book = books.value.find(b => b.id === id)
  if (book && !items.value.some(i => i.textbookId === id)) {
    items.value.push({ ...book, textbookId: id, quantity: 1 })
    invalidateConflicts()
  }
  selected.value = undefined
}

function removeBook(index) {
  items.value.splice(index, 1)
  invalidateConflicts()
}

function open(order) {
  invalidateAsync()
  ++studentSeq
  ++bookSeq
  findingStudent.value = false
  findingBook.value = false
  orderId.value = order?.id
  studentId.value = order?.studentId
  items.value = order ? order.items.map(i => ({ ...i })) : []
  students.value = []
  books.value = []
  selected.value = undefined
  if (props.admin) {
    if (order) students.value = [{ id: order.studentId, username: order.username, realName: order.studentName }]
    else searchStudents('')
  }
  visible.value = true
}
defineExpose({ open })

async function lookupConflicts() {
  const session = formSeq
  const seq = ++conflictSeq
  conflicts.value = []
  const textbookIds = [...new Set(items.value.map(i => i.textbookId))]
  if (!textbookIds.length || (props.admin && !studentId.value)) return []
  const params = { textbookIds: textbookIds.join(',') }
  if (props.admin) params.studentId = studentId.value
  if (orderId.value) params.excludeOrderId = orderId.value
  try {
    const data = await request.get(props.endpoint + '/conflicts', { params })
    if (session !== formSeq || seq !== conflictSeq || !visible.value) return null
    conflicts.value = Array.isArray(data) ? data : []
    return conflicts.value
  } catch {
    return null
  }
}

async function viewOriginal(item) {
  if (openingOrderId.value !== null) return
  const session = formSeq
  const current = ++detailSeq
  const formVersion = conflictSeq
  openingOrderId.value = item.orderId
  try {
    const data = await request.get(props.endpoint + '/' + item.orderId)
    if (session === formSeq && current === detailSeq && formVersion === conflictSeq && visible.value) {
      originalDetail.value?.open(data)
    }
  } catch {
    if (session === formSeq && current === detailSeq && formVersion === conflictSeq && visible.value) {
      await lookupConflicts()
    }
  } finally {
    if (session === formSeq && current === detailSeq) openingOrderId.value = null
  }
}

async function submit() {
  if (saving.value) return
  if (items.value.some(i => !Number.isInteger(i.quantity) || i.quantity < 1)) return ElMessage.warning('请填写每种教材的申请数量')
  const session = formSeq
  const current = ++submitSeq
  saving.value = true
  try {
    const found = await lookupConflicts()
    if (session !== formSeq || current !== submitSeq || !visible.value) return
    if (!found || found.length) return
    const data = { items: items.value.map(({ textbookId, quantity }) => ({ textbookId, quantity })) }
    if (props.admin) data.studentId = studentId.value
    committing.value = true
    try {
      if (orderId.value) await request.put(props.endpoint + '/' + orderId.value, data)
      else await request.post(props.endpoint, data)
    } finally {
      if (session === formSeq && current === submitSeq) committing.value = false
    }
    if (session !== formSeq || current !== submitSeq || !visible.value) return
    ElMessage.success(orderId.value ? '回收申请已修改' : '回收申请已提交')
    visible.value = false
    emit('saved')
  } catch {
    if (session !== formSeq || current !== submitSeq || !visible.value) return
    // 并发或状态变化导致保存失败后重新结构化定位，不解析错误提示文本。
    await lookupConflicts()
  } finally {
    if (session === formSeq && current === submitSeq) {
      saving.value = false
      committing.value = false
    }
  }
}
</script>

<style scoped>
.conflict-alert { margin-bottom: 14px; }
.conflict-list { max-height: 180px; overflow-y: auto; padding-right: 4px; }
.conflict-item { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 6px 16px; padding: 7px 0; }
.conflict-item + .conflict-item { border-top: 1px solid var(--el-color-warning-light-7); }
.conflict-book, .conflict-order { display: flex; align-items: center; flex-wrap: wrap; gap: 4px 10px; min-width: 0; }
.conflict-book strong { font-weight: 600; color: var(--el-text-color-primary); }
</style>
