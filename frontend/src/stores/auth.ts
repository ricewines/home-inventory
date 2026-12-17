import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { authApi } from '@/api'
import { getDeviceId, TOKEN_STORAGE_KEY } from '@/api/http'
import type { SessionUser } from '@/types'

const USER_KEY = 'hi_user'

function readUser(): SessionUser | null {
  try {
    const raw = localStorage.getItem(USER_KEY)
    return raw ? (JSON.parse(raw) as SessionUser) : null
  } catch {
    return null
  }
}

export const useAuthStore = defineStore('auth', () => {
  const token = ref<string>(localStorage.getItem(TOKEN_STORAGE_KEY) || '')
  const user = ref<SessionUser | null>(readUser())
  const deviceTrusted = ref<boolean>(localStorage.getItem('hi_device_trusted') === '1')

  const isLoggedIn = computed(() => !!token.value)
  const displayName = computed(() => user.value?.displayName || user.value?.username || '')

  function persist(session: SessionUser) {
    token.value = session.token
    user.value = session
    localStorage.setItem(TOKEN_STORAGE_KEY, session.token)
    localStorage.setItem(USER_KEY, JSON.stringify(session))
  }

  function clear() {
    token.value = ''
    user.value = null
    localStorage.removeItem(TOKEN_STORAGE_KEY)
    localStorage.removeItem(USER_KEY)
  }

  async function login(username: string, password: string) {
    const session = await authApi.login(username, password, getDeviceId())
    persist(session)
    return session
  }

  async function register(username: string, displayName: string, password: string) {
    const session = await authApi.register(username, displayName, password)
    persist(session)
    return session
  }

  async function deviceLogin() {
    const session = await authApi.deviceLogin(getDeviceId())
    persist(session)
    return session
  }

  async function logout() {
    try {
      await authApi.logout()
    } catch {
      // 忽略登出接口异常，前端会话始终清理
    }
    clear()
  }

  async function trustThisDevice(deviceName?: string) {
    await authApi.trustDevice(getDeviceId(), deviceName)
    deviceTrusted.value = true
    localStorage.setItem('hi_device_trusted', '1')
  }

  async function untrustThisDevice() {
    await authApi.untrustDevice(getDeviceId())
    deviceTrusted.value = false
    localStorage.removeItem('hi_device_trusted')
  }

  return {
    token, user, deviceTrusted, isLoggedIn, displayName,
    login, register, deviceLogin, logout, trustThisDevice, untrustThisDevice
  }
})
