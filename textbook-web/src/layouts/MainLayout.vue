<template>
  <el-container class="layout">
    <el-aside width="220px" class="aside">
      <div class="logo">教材征订系统</div>
      <el-menu :default-active="route.path" router class="menu">
        <el-menu-item v-for="m in visibleMenus" :key="m.path" :index="m.path">
          {{ m.title }}
        </el-menu-item>
      </el-menu>
    </el-aside>
    <el-container class="body-container">
      <el-header class="header">
        <div class="page-title">{{ route.meta.title || '' }}</div>
        <div class="user-box">
          <el-badge :value="unreadCount" :max="99" :hidden="unreadCount <= 0" class="notice-badge">
            <el-button text type="primary" @click="router.push('/notifications')">站内消息</el-button>
          </el-badge>
          <span class="user-name">{{ store.realName || store.username }}（{{ roleLabel }}）</span>
          <el-button type="primary" link @click="handleLogout">退出登录</el-button>
        </div>
      </el-header>
      <el-main class="main">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useUserStore } from '@/stores/user'
import { ROLE_LABELS } from '@/utils/auth'
import { inventoryRoutes } from '@/router/inventory'
import { phase2Routes } from '@/router/phase2'
import { marketRoutes } from '@/router/market'
import request from '@/utils/request'

const route = useRoute()
const router = useRouter()
const store = useUserStore()
const unreadCount = ref(0)
let pollTimer

const roleLabel = computed(() => ROLE_LABELS[store.role] || store.role)

const visibleMenus = computed(() => {
  const role = store.role
  return [
    ...menus.value,
    ...[...marketRoutes, ...phase2Routes].filter(r => r.meta.roles.includes(role))
      .map(r => ({ path: '/' + r.path, title: r.meta.title })),
    ...inventoryRoutes.filter(r => r.meta.roles.includes(role))
      .map(r => ({ path: '/' + r.path, title: r.meta.title }))
  ]
})

const menus = computed(() => {
  if (store.role === 'ADMIN') {
    return [
      { path: '/home', title: '首页' },
      { path: '/admin/selections', title: '教材选用审核' },
      { path: '/admin/order-batches', title: '征订批次管理' },
      { path: '/admin/users', title: '用户管理' },
      { path: '/admin/classes', title: '班级管理' }
    ]
  }
  if (store.role === 'TEACHER') {
    return [
      { path: '/home', title: '首页' },
      { path: '/teacher/selections', title: '教材选用申报' },
      { path: '/teacher/fulfillment', title: '班级征订情况' },
      { path: '/teacher/history', title: '历史记录' },
      { path: '/teacher/feedback', title: '教材反馈' },
      { path: '/teacher/profile', title: '个人中心' }
    ]
  }
  return [
    { path: '/student/textbooks', title: '我的教材' },
    { path: '/home', title: '首页' }
  ]
})

async function loadUnread() {
  try {
    const data = await request.get('/notifications/unread-count')
    unreadCount.value = Math.max(0, Number(data?.count) || 0)
  } catch {
    // 未读角标失败不打断当前页面，由站内消息页提供重试。
  }
}

function onNotificationsChanged() {
  loadUnread()
}

onMounted(() => {
  if (!store.realName) {
    store.fetchMe().catch(() => {})
  }
  loadUnread()
  window.addEventListener('phase2:notifications-changed', onNotificationsChanged)
  pollTimer = window.setInterval(loadUnread, 30000)
})

onUnmounted(() => {
  window.removeEventListener('phase2:notifications-changed', onNotificationsChanged)
  if (pollTimer) window.clearInterval(pollTimer)
})

watch(() => route.fullPath, () => {
  loadUnread()
})

async function handleLogout() {
  try {
    await ElMessageBox.confirm('确定退出登录吗？', '提示', {
      confirmButtonText: '退出',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  await store.logout()
  ElMessage.success('已退出登录')
  router.push('/login')
}
</script>

<style scoped>
.layout {
  height: 100vh;
}
.aside {
  background: #ffffff;
  border-right: 1px solid #e4e7ed;
  overflow-y: auto;
}
.logo {
  height: 60px;
  line-height: 60px;
  text-align: center;
  font-size: 17px;
  font-weight: 600;
  color: #303133;
  border-bottom: 1px solid #e4e7ed;
}
.menu {
  border-right: none;
}
.body-container {
  min-width: 0;
}
.header {
  height: 60px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  background: #ffffff;
  border-bottom: 1px solid #e4e7ed;
}
.page-title {
  font-size: 16px;
  font-weight: 600;
  color: #303133;
  white-space: nowrap;
}
.user-box {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  justify-content: flex-end;
}
.notice-badge {
  flex-shrink: 0;
}
.user-name {
  font-size: 14px;
  color: #606266;
}
.main {
  padding: 16px;
  overflow: auto;
}

@media (max-width: 768px) {
  .layout {
    height: auto;
    min-height: 100vh;
    flex-direction: column;
  }
  .aside {
    width: 100% !important;
    border-right: none;
    border-bottom: 1px solid #e4e7ed;
    overflow: visible;
  }
  .logo {
    height: 48px;
    line-height: 48px;
  }
  .menu {
    display: flex;
    flex-direction: row;
    overflow-x: auto;
    padding: 0 4px;
  }
  .menu :deep(.el-menu-item) {
    flex-shrink: 0;
    height: 44px;
    line-height: 44px;
    padding: 0 14px;
  }
  .body-container {
    width: 100%;
  }
  .header {
    height: auto;
    min-height: 56px;
    padding: 8px 12px;
    flex-wrap: wrap;
  }
  .main {
    padding: 12px;
    overflow: visible;
  }
  .user-name {
    max-width: 180px;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
}
</style>
