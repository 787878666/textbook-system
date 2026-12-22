<template>
  <div class="inventory-page">
    <InventorySummary :items="[
      ['教材总数', stats.total, '种'], ['在用教材', stats.active, '种'],
      ['新书可用', stats.newAvailable, '本'], ['旧书可用', stats.usedAvailable, '本']
    ]" />
    <el-card shadow="never">
      <el-form inline :model="query" @submit.prevent="search">
        <el-form-item label="关键字">
          <el-input v-model="query.keyword" placeholder="书名 / ISBN / 作者 / 出版社" clearable @clear="search" />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="query.status" clearable placeholder="全部" @change="search">
            <el-option label="在用" :value="1" /><el-option label="停用" :value="0" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button native-type="submit" type="primary">查询</el-button>
          <el-button @click="reset">重置</el-button>
        </el-form-item>
      </el-form>
      <div class="toolbar">
        <el-button type="primary" @click="open()">新增教材</el-button>
        <span class="muted">可用量 = 在库量 − 预占量</span>
      </div>
      <el-table v-loading="loading" :data="list" border stripe empty-text="暂无匹配教材">
        <el-table-column label="教材 / ISBN" min-width="200">
          <template #default="{row}">
            <div class="book-name">{{ row.title }}</div>
            <div class="muted">{{ row.isbn }} {{ row.edition }}</div>
          </template>
        </el-table-column>
        <el-table-column label="作者 / 出版社" min-width="142">
          <template #default="{row}">{{ row.author || '—' }}<div class="muted">{{ row.publisher }}</div></template>
        </el-table-column>
        <el-table-column label="新书单价" width="100" align="right">
          <template #default="{row}">{{ money(row.price) }}</template>
        </el-table-column>
        <el-table-column v-for="kind in ['new','used']" :key="kind" :label="kind==='new' ? '新书（本）' : '旧书（本）'" align="center">
          <el-table-column :prop="kind+'Stock'" label="在库" width="64" align="center" />
          <el-table-column :prop="kind+'LockedStock'" label="预占" width="64" align="center" />
          <el-table-column label="可用" width="66" align="center">
            <template #default="{row}">
              <strong :class="row[kind+'Available'] > 0 ? 'available' : 'empty'">{{ row[kind+'Available'] }}</strong>
            </template>
          </el-table-column>
        </el-table-column>
        <el-table-column label="状态" width="80" align="center">
          <template #default="{row}"><el-tag :type="row.status ? 'success' : 'info'">{{ row.status ? '在用' : '停用' }}</el-tag></template>
        </el-table-column>
        <el-table-column label="操作" width="162" fixed="right">
          <template #default="{row}">
            <el-button type="primary" link @click="open(row)">编辑</el-button>
            <el-button :type="row.status ? 'danger' : 'success'" link @click="toggle(row)">{{ row.status ? '停用' : '启用' }}</el-button>
            <el-button type="primary" link @click="router.push({ name: 'AdminInventoryRecords', query: { textbookId: row.id, title: row.title } })">流水</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="pager">
        <el-pagination v-model:current-page="query.page" v-model:page-size="query.size" background
          layout="total, sizes, prev, pager, next" :total="total" :page-sizes="[10,20,50]" @current-change="load" @size-change="search" />
      </div>
    </el-card>

    <el-dialog v-model="visible" class="inventory-dialog" :title="form.id ? '编辑教材' : '新增教材'" width="540px" destroy-on-close>
      <el-form ref="editor" :model="form" label-width="88px" @submit.prevent>
        <el-form-item label="ISBN" prop="isbn" :rules="required('ISBN')">
          <el-input v-model.trim="form.isbn" maxlength="20" :disabled="!!form.id" placeholder="请输入书号" />
        </el-form-item>
        <el-form-item label="教材名称" prop="title" :rules="required('教材名称')">
          <el-input v-model.trim="form.title" maxlength="150" />
        </el-form-item>
        <el-form-item label="作者"><el-input v-model.trim="form.author" maxlength="100" /></el-form-item>
        <el-form-item label="出版社" prop="publisher" :rules="required('出版社')">
          <el-input v-model.trim="form.publisher" maxlength="100" />
        </el-form-item>
        <el-form-item label="版次"><el-input v-model.trim="form.edition" maxlength="20" placeholder="如 第5版" /></el-form-item>
        <el-form-item label="新书单价" prop="price" :rules="required('新书单价')">
          <el-input-number v-model="form.price" :min="0.01" :max="99999999.99" :precision="2" controls-position="right" />
          <span style="margin-left:12px">元 / 本</span>
        </el-form-item>
        <div class="muted">教材库存由采购到货、旧书回收和发放自动更新。</div>
      </el-form>
      <template #footer>
        <el-button @click="visible=false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/utils/request'
import InventorySummary from '../inventory/InventorySummary.vue'
import { useInventoryList, money } from '../inventory/common'

const router = useRouter()
const endpoint = '/admin/textbooks'
const { query, list, total, stats, loading, load, search, reset } = useInventoryList(endpoint, { keyword: '', status: null })
const form = ref({})
const editor = ref()
const visible = ref(false)
const saving = ref(false)
const required = label => [{ required: true, message: '请输入' + label, trigger: 'blur' }]

function open(row = {}) {
  const { id, isbn, title, author, publisher, edition, price } = row
  form.value = { id, isbn, title, author, publisher, edition, price }
  visible.value = true
}

async function save() {
  if (saving.value || !await editor.value.validate().catch(() => false)) return
  saving.value = true
  try {
    const { id, ...data } = form.value
    if (id) await request.put(endpoint + '/' + id, data)
    else await request.post(endpoint, data)
    visible.value = false
    ElMessage.success('教材已保存')
    if (id) load()
    else reset()
  } catch {
    // 请求拦截器统一提示错误，保留表单。
  } finally {
    saving.value = false
  }
}

async function toggle(row) {
  const action = row.status ? '停用' : '启用'
  const effect = row.status ? '停用后教师不能新选用，仍可回收旧书。' : '启用后教师可选用该教材。'
  try {
    await ElMessageBox.confirm('确定' + action + '《' + row.title + '》？' + effect, action + '教材', { type: 'warning' })
    await request.put(endpoint + '/' + row.id + '/status', { status: row.status ? 0 : 1 })
    ElMessage.success('已' + action)
    load()
  } catch {
    // 已取消或请求失败
  }
}
onMounted(load)
</script>

<style scoped>
.available { color: #167c61; }
.empty { color: #b66a0b; }
</style>
