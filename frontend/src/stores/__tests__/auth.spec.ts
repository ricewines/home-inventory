import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'

vi.mock('@/api', () => ({
  authApi: {
    login: vi.fn(),
    register: vi.fn(),
    deviceLogin: vi.fn(),
    logout: vi.fn(),
    trustDevice: vi.fn(),
    untrustDevice: vi.fn()
  }
}))

vi.mock('@/api/http', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/api/http')>()
  return { ...actual, getDeviceId: () => 'dev-unit-test-001' }
})

import { authApi } from '@/api'
import { TOKEN_STORAGE_KEY } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

describe('认证状态（登录 / 登出 / 可信设备）', () => {
  beforeEach(() => {
    localStorage.clear()
    setActivePinia(createPinia())
    vi.mocked(authApi.login).mockReset()
    vi.mocked(authApi.logout).mockReset()
    vi.mocked(authApi.trustDevice).mockReset()
    vi.mocked(authApi.untrustDevice).mockReset()
  })

  it('登录成功：携带设备号、保存会话并更新计算属性', async () => {
    vi.mocked(authApi.login).mockResolvedValue({
      token: 'tok-123', username: 'admin', displayName: '管理员', role: 'admin', expiresInHours: 168
    })
    const store = useAuthStore()

    await store.login('admin', '123456')

    expect(authApi.login).toHaveBeenCalledWith('admin', '123456', 'dev-unit-test-001')
    expect(store.isLoggedIn).toBe(true)
    expect(store.displayName).toBe('管理员')
    expect(localStorage.getItem(TOKEN_STORAGE_KEY)).toBe('tok-123')
    expect(JSON.parse(localStorage.getItem('hi_user') || '{}').username).toBe('admin')
  })

  it('登录失败不写入本地会话', async () => {
    vi.mocked(authApi.login).mockRejectedValue(new Error('密码错误'))
    const store = useAuthStore()

    await expect(store.login('admin', 'wrong')).rejects.toThrow('密码错误')

    expect(store.isLoggedIn).toBe(false)
    expect(localStorage.getItem(TOKEN_STORAGE_KEY)).toBeNull()
  })

  it('登出清理会话；即使登出接口异常也保证本地清理', async () => {
    vi.mocked(authApi.login).mockResolvedValue({
      token: 'tok-123', username: 'admin', displayName: '管理员', role: 'admin'
    })
    const store = useAuthStore()
    await store.login('admin', '123456')

    vi.mocked(authApi.logout).mockRejectedValue(new Error('network down'))
    await store.logout()

    expect(store.isLoggedIn).toBe(false)
    expect(store.user).toBeNull()
    expect(localStorage.getItem(TOKEN_STORAGE_KEY)).toBeNull()
    expect(localStorage.getItem('hi_user')).toBeNull()
  })

  it('信任本机：调用接口并记录信任标记；取消信任时清除', async () => {
    vi.mocked(authApi.trustDevice).mockResolvedValue(undefined)
    vi.mocked(authApi.untrustDevice).mockResolvedValue(undefined)
    const store = useAuthStore()

    await store.trustThisDevice('厨房平板')

    expect(authApi.trustDevice).toHaveBeenCalledWith('dev-unit-test-001', '厨房平板')
    expect(store.deviceTrusted).toBe(true)
    expect(localStorage.getItem('hi_device_trusted')).toBe('1')

    await store.untrustThisDevice()

    expect(authApi.untrustDevice).toHaveBeenCalledWith('dev-unit-test-001')
    expect(store.deviceTrusted).toBe(false)
    expect(localStorage.getItem('hi_device_trusted')).toBeNull()
  })

  it('displayName 缺省时回退为用户名', async () => {
    vi.mocked(authApi.login).mockResolvedValue({
      token: 'tok-456', username: '池老师', displayName: '', role: 'admin'
    })
    const store = useAuthStore()

    await store.login('池老师', '8888')

    expect(store.displayName).toBe('池老师')
  })
})
