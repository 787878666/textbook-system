<template>
  <div class="page-card">
    <el-card shadow="never">
      <el-form :inline="true" :model="query" @submit.prevent>
        <el-form-item label="关键字">
          <el-input
            v-model="query.keyword"
            clearable
            placeholder="班级编号/名称/专业"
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
        <el-button type="primary" @click="openCreate">新增班级</el-button>
      </div>

      <el-table v-loading="loading" :data="list" border stripe>
        <el-table-column prop="classNo" label="班级编号" min-width="120" />
        <el-table-column prop="className" label="班级名称" min-width="140" />
        <el-table-column prop="college" label="所属学院" min-width="150" />
        <el-table-column prop="major" label="专业" min-width="140" />
        <el-table-column prop="grade" label="年级" width="90" align="center" />
        <el-table-column prop="studentCount" label="人数" width="90" align="center" />
        <el-table-column label="操作" width="140" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" link @click="openEdit(row)">编辑</el-button>
            <el-button type="danger" link @click="handleDelete(row)">删除</el-button>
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

    <el-dialog v-model="dialogVisible" :title="dialogMode === 'create' ? '新增班级' : '编辑班级'" width="520px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-form-item label="班级编号" prop="classNo">
          <el-input v-model="form.classNo" placeholder="如 2024-01" maxlength="30" />
        </el-form-item>
        <el-form-item label="班级名称" prop="className">
          <el-input v-model="form.className" placeholder="如 软件工程2024级1班" maxlength="50" />
        </el-form-item>
        <el-form-item label="所属学院" prop="college">
          <el-input v-model="form.college" placeholder="如 计算机学院" maxlength="100" />
        </el-form-item>
        <el-form-item label="专业" prop="major">
          <el-input v-model="form.major" placeholder="如 软件工程" maxlength="100" />
        </el-form-item>
        <el-form-item label="年级" prop="grade">
          <el-input-number v-model="form.grade" :min="1900" :max="2100" :step="1" step-strictly />
        </el-form-item>
        <el-form-item label="班级人数" prop="studentCount">
          <el-input-number v-model="form.studentCount" :min="0" :max="1000" :step="1" step-strictly />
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

const loading = ref(false)
const list = ref([])
const total = ref(0)
const query = reactive({ keyword: '', page: 1, size: 10 })

const dialogVisible = ref(false)
const dialogMode = ref('create')
const submitting = ref(false)
const formRef = ref()
const form = reactive({
  id: null,
  classNo: '',
  className: '',
  college: '',
  major: '',
  grade: new Date().getFullYear(),
  studentCount: 0
})

const rules = {
  classNo: [{ required: true, message: '请输入班级编号', trigger: 'blur' }],
  className: [{ required: true, message: '请输入班级名称', trigger: 'blur' }],
  college: [{ required: true, message: '请输入所属学院', trigger: 'blur' }],
  major: [{ required: true, message: '请输入专业', trigger: 'blur' }],
  grade: [{ required: true, message: '请输入年级', trigger: 'change' }]
}

async function fetchList() {
  loading.value = true
  try {
    const data = await request.get('/admin/classes', {
      params: {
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

function handleSearch() {
  query.page = 1
  fetchList()
}

function handleReset() {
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
    classNo: '',
    className: '',
    college: '',
    major: '',
    grade: new Date().getFullYear(),
    studentCount: 0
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
    classNo: row.classNo,
    className: row.className,
    college: row.college,
    major: row.major,
    grade: row.grade,
    studentCount: row.studentCount ?? 0
  })
  dialogVisible.value = true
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
    classNo: form.classNo.trim(),
    className: form.className.trim(),
    college: form.college.trim(),
    major: form.major.trim(),
    grade: form.grade,
    studentCount: form.studentCount
  }
  try {
    if (dialogMode.value === 'create') {
      await request.post('/admin/classes', payload)
      ElMessage.success('新增成功')
    } else {
      await request.put(`/admin/classes/${form.id}`, payload)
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

async function handleDelete(row) {
  try {
    await ElMessageBox.confirm(`确定删除班级「${row.className}」吗？`, '提示', {
      confirmButtonText: '删除',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await request.delete(`/admin/classes/${row.id}`)
    ElMessage.success('删除成功')
    if (list.value.length === 1 && query.page > 1) {
      query.page -= 1
    }
    fetchList()
  } catch {
    // 已由拦截器提示（如班级下还有用户/课程）
  }
}

onMounted(fetchList)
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
</style>