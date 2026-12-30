<template>
  <div class="home-page">
    <el-card shadow="never" class="welcome-card">
      <div class="welcome-row">
        <div>
          <h2>欢迎，{{ dashboard?.displayName || store.realName || store.username }}</h2>
          <p>当前身份：{{ roleLabel }}</p>
        </div>
        <div class="welcome-actions">
          <el-button v-if="store.role === 'STUDENT'" type="primary" plain @click="router.push({ name: 'MyRecycles' })">
            我的旧书回收
          </el-button>
          <el-button :loading="loading" @click="loadDashboard">刷新</el-button>
        </div>
      </div>
    </el-card>

    <el-alert
      v-if="error"
      class="state-alert"
      :type="hasData ? 'warning' : 'error'"
      :title="hasData ? '首页刷新失败，当前显示上次结果' : '首页加载失败'"
      :closable="false"
      show-icon
    >
      <div class="alert-body">
        <span>{{ errorMessage }}</span>
        <el-button size="small" type="primary" plain :loading="loading" @click="loadDashboard">重试</el-button>
      </div>
    </el-alert>

    <div v-if="loading && !hasData" v-loading="true" class="loading-box">正在加载待办与通知…</div>

    <template v-else-if="hasData">
      <el-card shadow="never" class="block">
        <template #header>
          <div class="section-head">
            <span class="section-title">待办事项</span>
            <span class="section-tip">共 {{ todos.length }} 项，数量为 0 时已弱化显示</span>
          </div>
        </template>
        <div v-if="todos.length" class="todo-grid">
          <article
            v-for="todo in todos"
            :key="todo.key"
            class="todo-card"
            :class="{ muted: Number(todo.count) === 0, [`tone-${todo.tone || 'default'}`]: true, clickable: !!todo.path }"
            @click="go(todo.path)"
          >
            <div class="todo-top">
              <span class="todo-title">{{ todo.title }}</span>
              <strong class="todo-count">{{ todo.count ?? 0 }}</strong>
            </div>
            <p class="todo-desc">{{ todo.description || '点击查看详情' }}</p>
            <div class="todo-foot">
              <el-button
                v-if="todo.path"
                size="small"
                :type="Number(todo.count) === 0 ? 'info' : 'primary'"
                :plain="Number(todo.count) === 0"
                @click.stop="go(todo.path)"
              >{{ todo.actionLabel || '进入办理' }}</el-button>
              <span v-else class="readonly-tip">暂无可办理入口</span>
            </div>
          </article>
        </div>
        <el-empty v-else description="当前没有待办事项" :image-size="70" />
      </el-card>

      <el-card shadow="never" class="block">
        <template #header>
          <div class="section-head">
            <span class="section-title">最近通知</span>
            <el-button type="primary" link @click="router.push('/notifications')">查看全部</el-button>
          </div>
        </template>
        <div v-if="notifications.length" class="notice-list">
          <div v-for="notice in notifications" :key="notice.id" class="notice-row" :class="{ unread: !notice.isRead }">
            <div class="notice-main">
              <div class="notice-title-line">
                <span v-if="!notice.isRead" class="unread-dot"></span>
                <span class="notice-title">{{ notice.title || '站内通知' }}</span>
                <el-tag v-if="!notice.isRead" size="small" type="danger" effect="plain">未读</el-tag>
              </div>
              <div class="notice-content">{{ notice.content }}</div>
              <div class="notice-time">{{ formatDateTime(notice.createdAt) }}</div>
            </div>
            <div class="notice-actions">
              <el-button v-if="!notice.isRead" type="primary" link :loading="markingId === notice.id" @click="markRead(notice)">标为已读</el-button>
              <el-button v-if="notice.targetPath" type="primary" link @click="router.push(notice.targetPath)">前往办理</el-button>
            </div>
          </div>
        </div>
        <el-empty v-else description="暂无通知" :image-size="70" />
      </el-card>
    </template>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import request from '@/utils/request'
import { useUserStore } from '@/stores/user'
import { ROLE_LABELS } from '@/utils/auth'
import { errorText } from '@/utils/loadErrors'
import { formatDateTime } from '@/utils/phase2'

const router = useRouter()
const store = useUserStore()
const roleLabel = computed(() => ROLE_LABELS[store.role] || store.role)

const dashboard = ref(null)
const hasData = ref(false)
const loading = ref(false)
const error = ref(null)
const errorMessage = computed(() => errorText(error.value) || '加载首页数据失败，请稍后重试')
const markingId = ref(null)

const todos = computed(() => Array.isArray(dashboard.value?.todos) ? dashboard.value.todos : [])
const notifications = computed(() => (Array.isArray(dashboard.value?.notifications) ? dashboard.value.notifications : []).slice(0, 5))

async function loadDashboard() {
  if (loading.value) return
  loading.value = true
  try {
    const data = await request.get('/home/dashboard')
    dashboard.value = data && typeof data === 'object' ? data : { todos: [], notifications: [] }
    hasData.value = true
    error.value = null
  } catch (err) {
    error.value = err || new Error('加载首页失败')
  } finally {
    loading.value = false
  }
}

function go(path) {
  if (path) router.push(path)
}

function notifyChanged() {
  window.dispatchEvent(new CustomEvent('phase2:notifications-changed'))
}

async function markRead(notice) {
  if (!notice || notice.isRead || markingId.value != null) return
  markingId.value = notice.id
  try {
    await request.post(`/notifications/${notice.id}/read`)
    ElMessage.success('已标为已读')
    notifyChanged()
    await loadDashboard()
  } catch {
    // 请求拦截器已提示错误
  } finally {
    markingId.value = null
  }
}

onMounted(loadDashboard)
</script>

<style scoped>
.home-page {
  max-width: 1180px;
}
.block {
  margin-bottom: 16px;
}
.welcome-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}
h2 {
  margin: 0 0 6px;
  color: #303133;
  font-size: 20px;
}
p {
  color: #606266;
  margin: 6px 0;
  font-size: 14px;
}
.welcome-actions {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
.state-alert {
  margin-bottom: 14px;
}
.alert-body {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.loading-box {
  min-height: 140px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #909399;
  background: #fff;
  border-radius: 4px;
}
.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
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
.todo-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
  gap: 12px;
}
.todo-card {
  border: 1px solid #e4e7ed;
  border-left: 4px solid #409eff;
  border-radius: 8px;
  padding: 14px;
  background: #ffffff;
  min-width: 0;
  transition: box-shadow 0.15s ease;
}
.todo-card.clickable {
  cursor: pointer;
}
.todo-card.clickable:hover {
  box-shadow: 0 4px 14px rgba(64, 158, 255, 0.12);
}
.todo-card.muted {
  background: #fafafa;
  border-left-color: #c0c4cc;
}
.todo-card.tone-warning {
  border-left-color: #e6a23c;
}
.todo-card.tone-danger {
  border-left-color: #f56c6c;
}
.todo-card.tone-success {
  border-left-color: #67c23a;
}
.todo-card.tone-info {
  border-left-color: #909399;
}
.todo-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
}
.todo-title {
  color: #303133;
  font-weight: 600;
  line-height: 22px;
}
.todo-count {
  color: #409eff;
  font-size: 24px;
  line-height: 28px;
  flex-shrink: 0;
}
.todo-card.muted .todo-count,
.todo-card.muted .todo-title {
  color: #909399;
}
.todo-desc {
  min-height: 40px;
  line-height: 20px;
  color: #606266;
  font-size: 13px;
  margin: 8px 0 12px;
  white-space: pre-line;
}
.todo-foot {
  min-height: 28px;
  display: flex;
  align-items: center;
}
.readonly-tip {
  color: #909399;
  font-size: 12px;
}
.notice-list {
  display: flex;
  flex-direction: column;
}
.notice-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 14px;
  padding: 12px 0;
  border-bottom: 1px solid #ebeef5;
}
.notice-row:last-child {
  border-bottom: none;
}
.notice-main {
  min-width: 0;
  flex: 1;
}
.notice-title-line {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.unread-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #f56c6c;
  flex-shrink: 0;
}
.notice-title {
  color: #303133;
  font-weight: 500;
  line-height: 22px;
}
.notice-row.unread .notice-title {
  font-weight: 600;
}
.notice-content {
  margin-top: 4px;
  color: #606266;
  font-size: 13px;
  line-height: 20px;
  white-space: pre-line;
  word-break: break-word;
}
.notice-time {
  margin-top: 4px;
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
  .todo-grid {
    grid-template-columns: 1fr;
  }
  .notice-row {
    flex-direction: column;
    gap: 6px;
  }
  .notice-actions {
    flex-direction: row;
    align-items: center;
    gap: 12px;
  }
}
</style>
