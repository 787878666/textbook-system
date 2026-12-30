export const phase2Routes = [
  {
    path: 'admin/courses',
    name: 'AdminCourses',
    component: () => import('@/views/admin/AdminCourses.vue'),
    meta: { roles: ['ADMIN'], title: '开课与名单' }
  },
  {
    path: 'admin/cases',
    name: 'AdminCases',
    component: () => import('@/views/admin/AdminCases.vue'),
    meta: { roles: ['ADMIN'], title: '学生需求与教师申请' }
  },
  {
    path: 'admin/procurement',
    name: 'AdminProcurement',
    component: () => import('@/views/admin/AdminProcurement.vue'),
    meta: { roles: ['ADMIN'], title: '采购与验收' }
  },
  {
    path: 'teacher/workbench',
    name: 'TeachingWorkbench',
    component: () => import('@/views/teacher/TeachingWorkbench.vue'),
    meta: { roles: ['TEACHER'], title: '教学工作台' }
  },
  {
    path: 'student/cases',
    name: 'StudentCases',
    component: () => import('@/views/student/StudentCases.vue'),
    meta: { roles: ['STUDENT'], title: '我的需求' }
  },
  {
    path: 'notifications',
    name: 'Notifications',
    component: () => import('@/views/NotificationsPage.vue'),
    meta: { roles: ['ADMIN', 'TEACHER', 'STUDENT'], title: '站内消息' }
  }
]
