<template>
  <div class="page-card">
    <el-card shadow="never">
      <el-form :inline="true" :model="query" @submit.prevent>
        <el-form-item label="审核结果">
          <el-select v-model="query.result" clearable placeholder="全部" style="width: 120px" @change="handleSearch">
            <el-option label="通过" :value="1" />
            <el-option label="驳回" :value="2" />
          </el-select>
        </el-form-item>
        <el-form-item label="关键字">
          <el-input
            v-model="query.keyword"
            clearable
            placeholder="课程 / 教材 / 班级 / 意见"
            style="width: 240px"
            @keyup.enter="handleSearch"
            @clear="handleSearch"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="handleSearch">查询</el-button>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="list" border stripe>
        <el-table-column label="审核时间" width="145">
          <template #default="{ row }">{{ formatTime(row.reviewTime) }}</template>
        </el-table-column>
        <el-table-column label="课程" width="125">
          <template #default="{ row }">
            <div class="cell-main">{{ row.courseName }}</div>
            <div class="cell-sub">{{ row.courseCode }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="textbookTitle" label="选用教材" min-width="150" show-overflow-tooltip />
        <el-table-column label="用书班级" width="135">
          <template #default="{ row }">
            <div>{{ row.className }}</div>
            <div class="cell-sub">{{ row.classNo }} · {{ row.semester }}</div>
          </template>
        </el-table-column>
        <el-table-column label="审核结果" width="88" align="center">
          <template #default="{ row }">
            <el-tag :type="row.result === 1 ? 'success' : 'danger'">{{ row.resultName }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="审核意见" min-width="170" show-overflow-tooltip>
          <template #default="{ row }">{{ row.comment || '-' }}</template>
        </el-table-column>
        <el-table-column prop="reviewerName" label="审核人" width="95" />
        <el-table-column label="当前状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="statusType(row.currentSelectionStatus)" effect="plain">
              {{ row.currentStatusName }}
            </el-tag>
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
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import request from '@/utils/request'

const loading = ref(false)
const list = ref([])
const total = ref(0)
const query = reactive({ result: null, keyword: '', page: 1, size: 10 })

function formatTime(value) {
  return value ? String(value).replace('T', ' ').slice(0, 16) : '-'
}

function statusType(status) {
  return { 0: 'warning', 1: 'success', 2: 'danger', 3: 'info' }[status] || 'info'
}

async function fetchList() {
  loading.value = true
  try {
    const data = await request.get('/teacher/portal/history', {
      params: {
        result: query.result ?? undefined,
        keyword: query.keyword?.trim() || undefined,
        page: query.page,
        size: query.size
      }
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

function handleSearch() {
  query.page = 1
  fetchList()
}

function handleReset() {
  query.result = null
  query.keyword = ''
  query.page = 1
  fetchList()
}

function handleSizeChange() {
  query.page = 1
  fetchList()
}

onMounted(fetchList)
</script>

<style scoped>
.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 14px;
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
</style>
