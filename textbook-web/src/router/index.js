import { createRouter, createWebHistory } from 'vue-router'
import { homePath } from '@/utils/auth'
import { inventoryRoutes } from './inventory'
import { phase2Routes } from './phase2'
import { marketRoutes } from './market'

const routes = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/Login.vue'),
    meta: { public: true }
  },
  {
    path: '/',
    component: () => import('@/layouts/MainLayout.vue'),
    redirect: () => homePath(localStorage.getItem('role')),
    children: [
      ...phase2Routes,
      ...marketRoutes,
      ...inventoryRoutes,
      {
        path: 'home',
        name: 'Home',
        component: () => import('@/views/Home.vue'),
        meta: { title: '首页' }
      },
      {
        path: 'admin/users',
        name: 'AdminUsers',
        component: () => import('@/views/admin/UserManage.vue'),
        meta: { roles: ['ADMIN'], title: '用户管理' }
      },
      {
        path: 'admin/classes',
        name: 'AdminClasses',
        component: () => import('@/views/admin/ClassManage.vue'),
        meta: { roles: ['ADMIN'], title: '班级管理' }
      },
      {
        path: 'admin/selections',
        name: 'AdminSelections',
        component: () => import('@/views/admin/SelectionReview.vue'),
        meta: { roles: ['ADMIN'], title: '教材选用审核' }
      },
      {
        path: 'teacher/selections',
        name: 'TeacherSelections',
        component: () => import('@/views/teacher/SelectionManage.vue'),
        meta: { roles: ['TEACHER'], title: '教材选用申报' }
      },
      {
        path: 'teacher/fulfillment',
        name: 'TeacherFulfillment',
        component: () => import('@/views/teacher/Fulfillment.vue'),
        meta: { roles: ['TEACHER'], title: '班级征订情况' }
      },
      {
        path: 'teacher/history',
        name: 'TeacherHistory',
        component: () => import('@/views/teacher/History.vue'),
        meta: { roles: ['TEACHER'], title: '历史记录' }
      },
      {
        path: 'teacher/feedback',
        name: 'TeacherFeedback',
        component: () => import('@/views/teacher/Feedback.vue'),
        meta: { roles: ['TEACHER'], title: '教材反馈' }
      },
      {
        path: 'teacher/profile',
        name: 'TeacherProfile',
        component: () => import('@/views/teacher/Profile.vue'),
        meta: { roles: ['TEACHER'], title: '个人中心' }
      },
      {
        path: 'admin/order-batches',
        name: 'AdminOrderBatches',
        component: () => import('@/views/admin/OrderBatchManage.vue'),
        meta: { roles: ['ADMIN'], title: '征订批次管理' }
      },
      {
        path: 'student/textbooks',
        name: 'StudentTextbooks',
        component: () => import('@/views/student/MyTextbooks.vue'),
        meta: { roles: ['STUDENT'], title: '我的教材' }
      },
      {
        path: '403',
        name: 'Forbidden',
        component: () => import('@/views/Forbidden.vue'),
        meta: { title: '无权限' }
      }
    ]
  },
  {
    path: '/:pathMatch(.*)*',
    redirect: '/'
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

router.beforeEach((to) => {
  const token = localStorage.getItem('token')
  const role = localStorage.getItem('role')

  if (to.meta?.public) {
    if (token && to.path === '/login') {
      return homePath(role)
    }
    return true
  }
  if (!token) {
    return '/login'
  }
  if (to.meta?.roles && !to.meta.roles.includes(role)) {
    return '/403'
  }
  return true
})

export default router
