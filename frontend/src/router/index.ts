import { createRouter, createWebHashHistory, type RouteRecordRaw } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/LoginView.vue'),
    meta: { requiresAuth: false, title: '登录' }
  },
  {
    path: '/',
    component: () => import('@/components/AppShell.vue'),
    meta: { requiresAuth: true },
    children: [
      { path: '', name: 'dashboard', component: () => import('@/views/DashboardView.vue'), meta: { title: '概览' } },
      { path: 'items', name: 'items', component: () => import('@/views/ItemsView.vue'), meta: { title: '物品台账' } },
      { path: 'items/new', name: 'item-new', component: () => import('@/views/ItemFormView.vue'), meta: { title: '新增物品' } },
      { path: 'items/:id/edit', name: 'item-edit', component: () => import('@/views/ItemFormView.vue'), meta: { title: '编辑物品' } },
      { path: 'locations', name: 'locations', component: () => import('@/views/LocationsView.vue'), meta: { title: '五级位置' } },
      { path: 'expiry', name: 'expiry', component: () => import('@/views/ExpiryView.vue'), meta: { title: '临期看板' } },
      { path: 'forecast', name: 'forecast', component: () => import('@/views/ForecastView.vue'), meta: { title: '采购预测' } },
      { path: 'restock', name: 'restock', component: () => import('@/views/RestockView.vue'), meta: { title: '补货清单' } },
      { path: 'settings', name: 'settings', component: () => import('@/views/SettingsView.vue'), meta: { title: '设置与反馈' } }
    ]
  },
  { path: '/:pathMatch(.*)*', redirect: '/' }
]

const router = createRouter({
  history: createWebHashHistory(),
  routes
})

router.beforeEach((to) => {
  const auth = useAuthStore()
  const requiresAuth = to.meta.requiresAuth !== false
  if (requiresAuth && !auth.token) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  if (to.path === '/login' && auth.token) {
    return '/'
  }
  return true
})

router.afterEach((to) => {
  const title = (to.meta.title as string) || ''
  document.title = title ? `${title} · 家庭全屋库存` : '家庭全屋库存'
})

export default router
