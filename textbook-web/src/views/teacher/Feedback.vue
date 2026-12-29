<template>
  <div class="page-card">
    <el-card shadow="never">
      <div class="section-title">提交教材反馈</div>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="92px" class="feedback-form">
        <el-row :gutter="18">
          <el-col :span="14">
            <el-form-item label="反馈教材" prop="textbookId">
              <el-select v-model="form.textbookId" filterable placeholder="请选择教材" style="width: 100%">
                <el-option
                  v-for="book in textbooks"
                  :key="book.id"
                  :label="`${book.title}（${book.isbn}）`"
                  :value="book.id"
                />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="10">
            <el-form-item label="反馈类型" prop="feedbackType">
              <el-select v-model="form.feedbackType" style="width: 100%">
                <el-option v-for="item in TYPE_OPTIONS" :key="item.value" :label="item.label" :value="item.value" />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="反馈内容" prop="content">
          <el-input
            v-model="form.content"
            type="textarea"
            :rows="4"
            maxlength="1000"
            show-word-limit
            placeholder="请描述教材内容、版次印刷、使用建议或遇到的问题"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="submitting" @click="submitFeedback">提交反馈</el-button>
          <el-button @click="resetForm">清空</el-button>
        </el-form-item>
      </el-form>

      <div class="records-title">我的反馈记录</div>
      <el-table v-loading="loading" :data="list" border stripe>
        <el-table-column label="教材" min-width="180">
          <template #default="{ row }">
            <div class="cell-main">{{ row.textbookTitle || '-' }}</div>
            <div class="cell-sub">{{ row.publisher || '' }} · {{ row.isbn || '' }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="feedbackTypeName" label="反馈类型" width="100" />
        <el-table-column prop="content" label="反馈内容" min-width="260" show-overflow-tooltip />
        <el-table-column label="处理状态" width="95" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'warning'">{{ row.statusName }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="教务回复" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">{{ row.reply || '暂未回复' }}</template>
        </el-table-column>
        <el-table-column label="提交时间" width="145">
          <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
        </el-table-column>
      </el-table>

      <div class="pager">
        <el-pagination
          v-model:current-page="query.page"
          v-model:page-size="query.size"
          background
          layout="total, prev, pager, next"
          :total="total"
          @current-change="fetchList"
        />
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import request from '@/utils/request'

const TYPE_OPTIONS = [
  { value: 1, label: '教材内容' },
  { value: 2, label: '版次印刷' },
  { value: 3, label: '使用建议' },
  { value: 4, label: '其他' }
]

const textbooks = ref([])
const loading = ref(false)
const list = ref([])
const total = ref(0)
const query = reactive({ page: 1, size: 10 })
const formRef = ref()
const submitting = ref(false)
const form = reactive({ textbookId: null, feedbackType: 3, content: '' })
const rules = {
  textbookId: [{ required: true, message: '请选择教材', trigger: 'change' }],
  feedbackType: [{ required: true, message: '请选择反馈类型', trigger: 'change' }],
  content: [{ required: true, message: '请输入反馈内容', trigger: 'blur' }]
}

function formatTime(value) {
  return value ? String(value).replace('T', ' ').slice(0, 16) : '-'
}

async function fetchTextbooks() {
  try {
    textbooks.value = (await request.get('/teacher/selections/options/textbooks')) || []
  } catch {
    textbooks.value = []
  }
}

async function fetchList() {
  loading.value = true
  try {
    const data = await request.get('/teacher/portal/feedbacks', {
      params: { page: query.page, size: query.size }
    })
    list.value = data.list || []
    total.value = data.total || 0
  } catch {
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

function resetForm() {
  Object.assign(form, { textbookId: null, feedbackType: 3, content: '' })
  formRef.value?.clearValidate()
}

async function submitFeedback() {
  if (!formRef.value) return
  try {
    await formRef.value.validate()
  } catch {
    return
  }
  submitting.value = true
  try {
    await request.post('/teacher/portal/feedbacks', {
      textbookId: form.textbookId,
      feedbackType: form.feedbackType,
      content: form.content.trim()
    })
    ElMessage.success('教材反馈提交成功')
    resetForm()
    query.page = 1
    fetchList()
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    submitting.value = false
  }
}

onMounted(() => {
  fetchTextbooks()
  fetchList()
})
</script>

<style scoped>
.section-title,
.records-title {
  padding-left: 10px;
  margin-bottom: 16px;
  border-left: 3px solid #409eff;
  color: #303133;
  font-size: 15px;
  font-weight: 600;
  line-height: 20px;
}
.records-title {
  padding-top: 18px;
  margin-top: 4px;
  border-top: 1px solid #ebeef5;
  border-left: 0;
  padding-left: 0;
}
.feedback-form {
  padding: 4px 8px 0;
}
.cell-main {
  color: #303133;
  font-weight: 500;
  line-height: 21px;
}
.cell-sub {
  color: #909399;
  font-size: 12px;
  line-height: 18px;
}
.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 14px;
}
</style>
