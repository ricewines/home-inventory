import { beforeEach, describe, expect, it } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import Vant from 'vant'
import AppShell from '@/components/AppShell.vue'
import { useAppStore } from '@/stores/app'
import { useAuthStore } from '@/stores/auth'

class ResizeObserverStub {
  observe() {}
  unobserve() {}
  disconnect() {}
}

function makeRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', component: { template: '<div>home</div>' }, meta: { title: '概览' } },
      { path: '/items', component: { template: '<div>items</div>' }, meta: { title: '物品台账' } },
      { path: '/settings', component: { template: '<div>settings</div>' }, meta: { title: '设置与反馈' } },
      { path: '/login', component: { template: '<div>login</div>' }, meta: { title: '登录' } }
    ]
  })
}

describe('AppShell 应用外壳组件', () => {
  beforeEach(() => {
    ;(globalThis as unknown as { ResizeObserver: unknown }).ResizeObserver = ResizeObserverStub
    localStorage.clear()
    document.body.dataset.device = ''
    setActivePinia(createPinia())
  })

  async function mountShell() {
    const pinia = createPinia()
    setActivePinia(pinia)
    const auth = useAuthStore()
    auth.token = 'tok-test'
    auth.user = { token: 'tok-test', username: 'admin', displayName: '管理员', role: 'admin' }

    const router = makeRouter()
    await router.push('/')
    await router.isReady()

    const wrapper = mount(AppShell, {
      global: { plugins: [pinia, router, Vant] }
    })
    return { wrapper, router, auth }
  }

  it('渲染品牌、账号信息与导航菜单', async () => {
    const { wrapper } = await mountShell()
    const text = wrapper.text()

    expect(text).toContain('全屋库存')
    expect(text).toContain('管理员')
    expect(text).toContain('物品台账')
    expect(text).toContain('五级位置')
    expect(text).toContain('采购预测')
  })

  it('点击导航切换路由并高亮当前项', async () => {
    const { wrapper, router } = await mountShell()

    const itemsBtn = wrapper.findAll('.nav-item').find((b) => b.text().includes('物品台账'))
    expect(itemsBtn).toBeTruthy()
    await itemsBtn!.trigger('click')
    await flushPromises()

    expect(router.currentRoute.value.path).toBe('/items')
    expect(itemsBtn!.classes()).toContain('active')
  })

  it('点击设置入口打开隐藏设置面板（由 app store 控制）', async () => {
    const { wrapper } = await mountShell()
    const app = useAppStore()

    expect(app.settingsOpen).toBe(false)
    const settingsBtn = wrapper.find('.user-chip')
    await settingsBtn.trigger('click')

    expect(app.settingsOpen).toBe(true)
  })
})
