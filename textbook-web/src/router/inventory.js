const recyclePage = () => import('@/views/recycle/RecycleManage.vue')

export const inventoryRoutes = [
  {
    path: 'admin/textbooks', name: 'AdminTextbooks',
    component: () => import('@/views/admin/TextbookManage.vue'),
    meta: { roles: ['ADMIN'], title: '教材与库存管理' }
  },
  {
    path: 'admin/recycles', name: 'AdminRecycles', component: recyclePage,
    meta: { roles: ['ADMIN'], title: '旧书回收管理' }
  },
  {
    path: 'admin/inventory-records', name: 'AdminInventoryRecords',
    component: () => import('@/views/admin/InventoryRecords.vue'),
    meta: { roles: ['ADMIN'], title: '库存流水管理' }
  },
  {
    path: 'student/recycles', name: 'MyRecycles', component: recyclePage,
    meta: { roles: ['STUDENT'], title: '我的旧书回收' }
  }
]
