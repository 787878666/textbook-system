export const marketRoutes = [
  {
    path: 'student/market', name: 'CampusMarket',
    component: () => import('@/views/market/CampusMarket.vue'),
    meta: { roles: ['STUDENT'], title: '校园二手书市' }
  },
  {
    path: 'admin/market', name: 'MarketReports',
    component: () => import('@/views/market/Reports.vue'),
    props: { admin: true },
    meta: { roles: ['ADMIN'], title: '书市异常处理' }
  }
]
