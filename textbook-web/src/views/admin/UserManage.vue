<template>
  <div class="page-card">
    <el-card shadow="never">
      <el-form :inline="true" :model="query" @submit.prevent>
        <el-form-item label="角色">
          <el-select v-model="query.role" clearable placeholder="全部" style="width: 140px" @change="handleSearch">
            <el-option v-for="r in ROLE_OPTIONS" :key="r.value" :label="r.label" :value="r.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="关键字">
          <el-input
            v-model="query.keyword"
            clearable
            placeholder="学号/工号/姓名"
            style="width: 200px"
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
        <el-button type="primary" @click="openCreate">新增用户</el-button>
      </div>

      <el-table v-loading="loading" :data="list" border stripe>
        <el-table-column prop="username" label="学号 / 工号" min-width="120" />
        <el-table-column prop="realName" label="姓名" min-width="100" />
        <el-table-column label="角色" width="110">
          <template #default="{ row }">
            <el-tag :type="roleTagType(row.role)">{{ ROLE_LABELS[row.role] || row.role }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="className" label="班级" min-width="120">
          <template #default="{ row }">{{ row.className || '-' }}</template>
        </el-table-column>
        <el-table-column prop="college" label="院系" min-width="130">
          <template #default="{ row }">{{ row.college || '-' }}</template>
        </el-table-column>
        <el-table-column prop="phone" label="手机" width="130">
          <template #default="{ row }">{{ row.phone || '-' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-switch
              :model-value="row.status"
              :active-value="1"
              :inactive-value="0"
              @change="(val) => toggleStatus(row, val)"
            />
          </template>
        </el-table-column>
        <el-table-column prop="createTime" label="创建时间" width="170">
          <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="180" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link @click="openEdit(row)">编辑</el-button>
            <el-button type="warning" link @click="resetPassword(row)">重置密码</el-button>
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

    <el-dialog v-model="dialogVisible" :title="dialogMode === 'create' ? '新增用户' : '编辑用户'" width="520px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-form-item label="学号/工号" prop="username">
          <el-input v-model="form.username" :disabled="dialogMode === 'edit'" placeholder="如 2024001 / T001" maxlength="50" />
        </el-form-item>
        <el-form-item label="姓名" prop="realName">
          <el-input v-model="form.realName" placeholder="真实姓名" maxlength="50" />
        </el-form-item>
        <el-form-item label="角色" prop="role">
          <el-select v-model="form.role" :disabled="dialogMode === 'edit'" style="width: 100%" @change="onRoleChange">
            <el-option v-for="r in ROLE_OPTIONS" :key="r.value" :label="r.label" :value="r.value" />
          </el-select>
          <div v-if="dialogMode === 'edit'" class="form-tip">角色创建后不可修改</div>
        </el-form-item>
        <el-form-item v-if="form.role === 'STUDENT'" label="所属班级" prop="classId">
          <el-select v-model="form.classId" filterable placeholder="请选择班级" style="width: 100%">
            <el-option v-for="c in classes" :key="c.id" :label="`${c.className}（${c.classNo}）`" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="form.role === 'TEACHER'" label="所属院系" prop="college">
          <el-input v-model="form.college" placeholder="如 计算机学院" maxlength="100" />
        </el-form-item>
        <el-form-item label="手机号" prop="phone">
          <el-input v-model="form.phone" placeholder="选填" maxlength="20" />
        </el-form-item>
        <el-form-item label="状态" prop="status">
          <el-radio-group v-model="form.status">
            <el-radio :value="1">正常</el-radio>
            <el-radio :value="0">禁用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitForm">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '@/utils/request'
import { ROLE_LABELS, ROLE_OPTIONS } from '@/utils/auth'

const loading = ref(false)
const list = ref([])
const total = ref(0)
const classes = ref([])
const query = reactive({ role: '', keyword: '', page: 1, size: 10 })

const dialogVisible = ref(false)
const dialogMode = ref('create')
const submitting = ref(false)
const formRef = ref()
const form = reactive({
  id: null,
  username: '',
  realName: '',
  role: 'STUDENT',
  classId: null,
  college: '',
  phone: '',
  status: 1
})

const rules = {
  username: [{ required: true, message: '请输入学号/工号', trigger: 'blur' }],
  realName: [{ required: true, message: '请输入姓名', trigger: 'blur' }],
  role: [{ required: true, message: '请选择角色', trigger: 'change' }],
  classId: [
    {
      validator: (rule, value, callback) => {
        if (form.role === 'STUDENT' && !value) {
          callback(new Error('请选择所属班级'))
        } else {
          callback()
        }
      },
      trigger: 'change'
    }
  ]
}

function roleTagType(role) {
  if (role === 'ADMIN') return 'warning'
  if (role === 'TEACHER') return 'success'
  return ''
}

function formatTime(t) {
  return t ? String(t).replace('T', ' ').slice(0, 19) : '-'
}

async function fetchList() {
  loading.value = true
  try {
    const data = await request.get('/admin/users', {
      params: {
        role: query.role || undefined,
        keyword: query.keyword?.trim() || undefined,
        page: query.page,
        size: query.size
      }
    })
    list.value = data.list || []
    total.value = data.total || 0
  } catch {
    // 已由拦截器提示
  } finally {
    loading.value = false
  }
}

async function fetchClasses() {
  try {
    classes.value = (await request.get('/admin/classes/options')) || []
  } catch {
    classes.value = []
  }
}

function handleSearch() {
  query.page = 1
  fetchList()
}

function handleReset() {
  query.role = ''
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
    username: '',
    realName: '',
    role: 'STUDENT',
    classId: null,
    college: '',
    phone: '',
    status: 1
  })
  formRef.value?.clearValidate()
}

function openCreate() {
  dialogMode.value = 'create'
  resetForm()
  dialogVisible.value = true
}

function openEdit(row) {
  dialogMode.value = 'edit'
  resetForm()
  Object.assign(form, {
    id: row.id,
    username: row.username,
    realName: row.realName,
    role: row.role,
    classId: row.classId ?? null,
    college: row.college || '',
    phone: row.phone || '',
    status: row.status
  })
  dialogVisible.value = true
}

function onRoleChange() {
  if (form.role !== 'STUDENT') form.classId = null
  if (form.role !== 'TEACHER') form.college = ''
  formRef.value?.clearValidate(['classId'])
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
    username: form.username.trim(),
    realName: form.realName.trim(),
    role: form.role,
    classId: form.role === 'STUDENT' ? form.classId : null,
    college: form.role === 'TEACHER' ? form.college.trim() : null,
    phone: form.phone.trim() || null,
    status: form.status
  }
  try {
    if (dialogMode.value === 'create') {
      const data = await request.post('/admin/users', payload)
      ElMessage.success(`新增成功，初始密码：${data.defaultPassword}`)
    } else {
      await request.put(`/admin/users/${form.id}`, payload)
      ElMessage.success('修改成功')
    }
    dialogVisible.value = false
    fetchList()
  } catch {
    // 已由拦截器提示
  } finally {
    submitting.value = false
  }
}

async function resetPassword(row) {
  try {
    const { value } = await ElMessageBox.prompt(`为用户「${row.realName}」设置新密码`, '重置密码', {
      confirmButtonText: '确定',
      cancelButtonText: '取消',
      inputType: 'password',
      inputPattern: /^.{6,32}$/,
      inputErrorMessage: '密码长度需在 6~32 位之间'
    })
    await request.put(`/admin/users/${row.id}/password`, { password: value })
    ElMessage.success('密码已重置')
  } catch {
    // 取消或已由拦截器提示
  }
}

async function toggleStatus(row, val) {
  try {
    await request.put(`/admin/users/${row.id}`, {
      username: row.username,
      realName: row.realName,
      role: row.role,
      classId: row.classId,
      college: row.college,
      phone: row.phone,
      status: val
    })
    ElMessage.success(val === 1 ? '已启用' : '已禁用')
  } catch {
    // 已由拦截器提示
  } finally {
    fetchList()
  }
}

onMounted(() => {
  fetchList()
  fetchClasses()
})
</script>

<style scoped>
.toolbar {
  margin-bottom: 12px;
}
.pager {
  margin-top: 14px;
  display: flex;
  justify-content: flex-end;
}
.form-tip {
  font-size: 12px;
  color: #909399;
  line-height: 18px;
}
</style>