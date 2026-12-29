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
    <el-container>
      <el-header class="header">
        <div class="page-title">{{ route.meta.title || '' }}</div>
        <div class="user-box">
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
import { computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useUserStore } from '@/stores/user'
import { ROLE_LABELS } from '@/utils/auth'
import { inventoryRoutes } from '@/router/inventory'

const route = useRoute()
const router = useRouter()
const store = useUserStore()

const roleLabel = computed(() => ROLE_LABELS[store.role] || store.role)

// 保留原有角色菜单，仅追加该角色有权访问的 D 模块入口。
const visibleMenus = computed(() => [
  ...menus.value,
  ...inventoryRoutes.filter(r => r.meta.roles.includes(store.role))
    .map(r => ({ path: '/' + r.path, title: r.meta.title }))
])

const menus = computed(() => {
  if (store.role === 'ADMIN') {
    return [
      { path: '/admin/selections', title: '教材选用审核' },
      { path: '/admin/order-batches', title: '征订批次管理' },
      { path: '/admin/users', title: '用户管理' },
      { path: '/admin/classes', title: '班级管理' }
    ]
  }
  if (store.role === 'TEACHER') {
    return [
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

onMounted(() => {
  if (!store.realName) {
    store.fetchMe().catch(() => {})
  }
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
.header {
  height: 60px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: #ffffff;
  border-bottom: 1px solid #e4e7ed;
}
.page-title {
  font-size: 16px;
  font-weight: 600;
  color: #303133;
}
.user-box {
  display: flex;
  align-items: center;
  gap: 12px;
}
.user-name {
  font-size: 14px;
  color: #606266;
}
.main {
  padding: 16px;
  overflow: auto;
}
</style>
