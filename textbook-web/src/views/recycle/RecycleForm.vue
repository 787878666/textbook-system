<template>
  <el-dialog v-model="visible" :title="orderId ? '修改回收申请' : admin ? '代登记回收' : '申请旧书回收'"
    width="810px" class="inventory-dialog" :close-on-click-modal="false" :close-on-press-escape="!saving"
    :show-close="!saving" destroy-on-close>
    <el-form label-width="82px" :disabled="saving" @submit.prevent>
      <el-form-item v-if="admin" label="交书学生" required>
        <el-select v-model="studentId" placeholder="输入学号或姓名搜索" filterable remote clearable
          :remote-method="searchStudents" :disabled="!!orderId" :loading="findingStudent">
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
            {{ b.title }} {{ b.edition }} · {{ b.isbn }} · {{ formatYuan(b.recyclePrice) }} / 本 {{ b.status === 0 ? '（停用可回收）' : '' }}
          </el-option>
        </el-select>
        <div class="muted">在用和停用教材均可申请，回收单价为新书价的 50%。请按实物核对 ISBN 和版次。</div>
      </el-form-item>
    </el-form>
    <div v-if="orderId" class="quote-note">
      原单教材保留原报价和版次，新增教材按当前回收价计算。
    </div>
    <el-table :data="items" border max-height="340" empty-text="请先搜索并添加要回收的教材">
      <el-table-column label="教材 / ISBN" min-width="205">
        <template #default="{row}">{{ row.title }}<div class="muted">{{ row.isbn }} {{ row.edition }}</div></template>
      </el-table-column>
      <el-table-column label="回收单价" width="122" align="right">
        <template #default="{row}">
          <div>{{ formatYuan(row.recyclePrice) }}</div>
          <div v-if="orderId" class="price-source">{{ row.priceSource === 'snapshot' ? '原报价' : '当前报价' }}</div>
        </template>
      </el-table-column>
      <el-table-column label="申请数量" width="148" align="center">
        <template #default="{row}">
          <el-input-number v-model="row.quantity" :min="1" :max="1000" step-strictly :disabled="saving" style="width:100%;max-width:118px" :aria-label="row.title+'申请数量'" />
        </template>
      </el-table-column>
      <el-table-column label="小计" width="118" align="right">
        <template #default="{row}">{{ formatRecycleAmount(recycleSubtotalCents(row)) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="70" align="center">
        <template #default="{$index}"><el-button link type="danger" :disabled="saving" @click="items.splice($index,1)">移除</el-button></template>
      </el-table-column>
    </el-table>
    <div class="summary-line">{{ items.length }} 种 · 共 {{ estimate.count }} 本　预计回收 <strong class="amount">{{ estimate.totalText }}</strong></div>
    <template #footer>
      <el-button :disabled="saving" @click="visible=false">取消</el-button>
      <el-button type="primary" :loading="saving" :disabled="!items.length || (admin && !studentId)" @click="submit">
        {{ orderId ? '保存修改' : '提交申请' }}
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/utils/request'
import { formatYuan } from '@/utils/decimal'
import {
  lineForBook,
  computeRecycleEstimate,
  recycleSubtotalCents,
  formatRecycleAmount,
  describeRecycleSubmission
} from '@/utils/recycleEstimate'

const props = defineProps({ admin: Boolean, endpoint: String })
const emit = defineEmits(['saved'])
const visible = ref(false)
const saving = ref(false)
const orderId = ref()
const studentId = ref()
const students = ref([])
const items = ref([])
let originals = []
const books = ref([])
const selected = ref()
const findingBook = ref(false)
const findingStudent = ref(false)
const estimate = computed(() => computeRecycleEstimate(items.value))
let bookSeq = 0
let studentSeq = 0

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

function addBook(id) {
  const book = books.value.find(b => b.id === id)
  if (book && !items.value.some(i => i.textbookId === id)) {
    items.value.push(lineForBook(book, originals))
  }
  selected.value = undefined
}

function open(order) {
  ++studentSeq
  ++bookSeq
  findingBook.value = false
  findingStudent.value = false
  orderId.value = order?.id
  studentId.value = order?.studentId
  originals = order?.items || []
  items.value = originals.map(i => ({ ...i, priceSource: 'snapshot' }))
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

async function submit() {
  if (saving.value) return
  if (items.value.some(i => !Number.isInteger(i.quantity) || i.quantity < 1)) return ElMessage.warning('请填写每种教材的申请数量')
  const data = { items: items.value.map(({ textbookId, quantity }) => ({ textbookId, quantity })) }
  if (props.admin) data.studentId = studentId.value
  const editing = !!orderId.value
  const localEstimate = computeRecycleEstimate(items.value)
  saving.value = true
  try {
    const response = editing
      ? await request.put(props.endpoint + '/' + orderId.value, data)
      : await request.post(props.endpoint, data)
    const outcome = describeRecycleSubmission({
      orderId: editing ? orderId.value : undefined,
      response,
      localTotalCents: localEstimate.totalCents
    })
    if (outcome.kind === 'MISMATCH') {
      await ElMessageBox.alert(outcome.message, outcome.title, {
        type: 'warning',
        confirmButtonText: '知道了',
        closeOnClickModal: false
      }).catch(() => {})
    } else {
      ElMessage.success(outcome.message)
    }
    visible.value = false
    emit('saved')
  } catch {
    // 重复申请等错误由请求拦截器显示，保留明细。
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
.quote-note {
  margin: 0 0 10px;
  padding: 8px 10px;
  color: #606266;
  font-size: 12px;
  line-height: 18px;
  background: #f4f4f5;
  border-radius: 4px;
}
.price-source {
  color: #909399;
  font-size: 12px;
  line-height: 16px;
}
</style>
