<template>
  <div class="notifications-page">
    <el-card shadow="never" class="block">
      <template #header>
        <div class="head-row">
          <div class="head-left">
            <span class="title">站内消息</span>
            <el-radio-group v-model="filter" size="small" @change="load">
              <el-radio-button value="all">全部</el-radio-button>
              <el-radio-button value="unread">仅未读</el-radio-button>
            </el-radio-group>
          </div>
          <div class="head-actions">
            <el-button :loading="loading" @click="load">刷新</el-button>
            <el-button type="primary" plain :loading="markingAll" :disabled="loading || !list.length" @click="markAllRead">全部已读</el-button>
          </div>
        </div>
      </template>

      <el-alert
        v-if="error"
        class="state-alert"
        :type="hasData ? 'warning' : 'error'"
        :title="hasData ? '消息刷新失败，当前显示上次结果' : '消息加载失败'"
        :closable="false"
        show-icon
      >
        <div class="alert-body">
          <span>{{ errorMessage }}</span>
          <el-button size="small" type="primary" plain :loading="loading" @click="load">重试</el-button>
        </div>
      </el-alert>

      <div v-loading="loading" class="list-wrap">
        <div v-if="list.length" class="notice-list">
          <article v-for="notice in list" :key="notice.id" class="notice-item" :class="{ unread: !notice.isRead }">
            <div class="notice-body">
              <div class="notice-head">
                <span v-if="!notice.isRead" class="dot"></span>
                <span class="notice-title">{{ notice.title || '站内通知' }}</span>
                <el-tag v-if="!notice.isRead" type="danger" size="small" effect="plain">未读</el-tag>
                <el-tag v-else type="info" size="small" effect="plain">已读</el-tag>
                <el-tag v-if="notice.bizType" type="info" size="small">{{ notice.bizType }}</el-tag>
              </div>
              <div class="notice-content">{{ notice.content || '（无正文）' }}</div>
              <div class="notice-time">{{ formatDateTime(notice.createdAt) }}<span v-if="notice.readAt"> · 已读于 {{ formatDateTime(notice.readAt) }}</span></div>
            </div>
            <div class="notice-actions">
              <el-button v-if="!notice.isRead" type="primary" link :loading="markingId === notice.id" @click="markRead(notice)">标为已读</el-button>
              <el-button v-if="notice.targetPath" type="primary" link @click="goTarget(notice.targetPath)">前往办理</el-button>
            </div>
          </article>
        </div>
        <el-empty
          v-else-if="!loading"
          :description="emptyText"
          :image-size="82"
        />
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import request from '@/utils/request'
import { errorText } from '@/utils/loadErrors'
import { extractList, formatDateTime } from '@/utils/phase2'

const router = useRouter()
const filter = ref('all')
const list = ref([])
const hasData = ref(false)
const loading = ref(false)
const error = ref(null)
const markingId = ref(null)
const markingAll = ref(false)

const errorMessage = computed(() => errorText(error.value) || '加载站内消息失败，请稍后重试')
const emptyText = computed(() => {
  if (error.value && !hasData.value) return '消息加载失败，请点击重试'
  if (error.value && hasData.value) return '上次成功加载时没有符合条件的消息'
  return filter.value === 'unread' ? '没有未读消息' : '暂无站内消息'
})

function notifyChanged() {
  window.dispatchEvent(new CustomEvent('phase2:notifications-changed'))
}

async function load() {
  if (loading.value) return
  loading.value = true
  try {
    const data = await request.get('/notifications', {
      params: filter.value === 'unread' ? { unreadOnly: true } : undefined
    })
    list.value = extractList(data)
    hasData.value = true
    error.value = null
  } catch (err) {
    error.value = err || new Error('加载消息失败')
  } finally {
    loading.value = false
  }
}

async function markRead(notice) {
  if (!notice || notice.isRead || markingId.value != null) return
  markingId.value = notice.id
  try {
    await request.post(`/notifications/${notice.id}/read`)
    ElMessage.success('已标为已读')
    notifyChanged()
    await load()
  } catch {
    // 请求拦截器已提示错误
  } finally {
    markingId.value = null
  }
}

async function markAllRead() {
  if (markingAll.value) return
  markingAll.value = true
  try {
    const data = await request.post('/notifications/read-all')
    const updated = Number(data?.updated) || 0
    ElMessage.success(updated > 0 ? `已将 ${updated} 条消息标为已读` : '没有未读消息')
    notifyChanged()
    await load()
  } catch {
    // 请求拦截器已提示错误
  } finally {
    markingAll.value = false
  }
}

function goTarget(targetPath) {
  if (!targetPath) return
  const path = String(targetPath).startsWith('/') ? String(targetPath) : `/${targetPath}`
  router.push(path)
}

onMounted(load)
</script>

<style scoped>
.notifications-page {
  max-width: 1000px;
}
.head-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.head-left {
  display: flex;
  align-items: center;
  gap: 14px;
  flex-wrap: wrap;
}
.title {
  font-size: 16px;
  font-weight: 600;
  color: #303133;
}
.head-actions {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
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
.list-wrap {
  min-height: 120px;
}
.notice-item {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 16px;
  padding: 14px 4px;
  border-bottom: 1px solid #ebeef5;
}
.notice-item:last-child {
  border-bottom: none;
}
.notice-item.unread {
  background: #f8fbff;
  border-radius: 6px;
  padding-left: 12px;
  padding-right: 12px;
}
.notice-body {
  flex: 1;
  min-width: 0;
}
.notice-head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #f56c6c;
}
.notice-title {
  font-weight: 600;
  color: #303133;
  line-height: 22px;
}
.notice-content {
  margin-top: 6px;
  color: #606266;
  font-size: 14px;
  line-height: 22px;
  white-space: pre-line;
  word-break: break-word;
}
.notice-time {
  margin-top: 6px;
  color: #909399;
  font-size: 12px;
}
.notice-actions {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;
  flex-shrink: 0;
}
.notice-actions .el-button + .el-button {
  margin-left: 0;
}
@media (max-width: 768px) {
  .notice-item {
    flex-direction: column;
    gap: 8px;
  }
  .notice-actions {
    flex-direction: row;
    align-items: center;
    gap: 12px;
  }
}
</style>
