import { beforeEach, describe, expect, it } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useAppStore } from '@/stores/app'

/** 模拟浏览器设备信息（UA / 平台 / 触摸点 / 屏幕宽度）。 */
function setDeviceEnv(opts: {
  userAgent?: string
  platform?: string
  maxTouchPoints?: number
  width?: number
}) {
  Object.defineProperty(navigator, 'userAgent', { configurable: true, value: opts.userAgent ?? 'Mozilla/5.0 (Windows NT 10.0; Win64; x64)' })
  Object.defineProperty(navigator, 'platform', { configurable: true, value: opts.platform ?? 'Win32' })
  Object.defineProperty(navigator, 'maxTouchPoints', { configurable: true, value: opts.maxTouchPoints ?? 0 })
  Object.defineProperty(window, 'innerWidth', { configurable: true, value: opts.width ?? 1440 })
  Object.defineProperty(screen, 'width', { configurable: true, value: opts.width ?? 1440 })
}

describe('应用外壳状态（设备形态与设置面板）', () => {
  beforeEach(() => {
    localStorage.clear()
    document.body.dataset.device = ''
    // 默认桌面环境
    setDeviceEnv({})
    setActivePinia(createPinia())
  })

  it('未保存偏好时按浏览器设备信息推断设备形态', () => {
    // 桌面：Windows UA，无触摸
    setDeviceEnv({ userAgent: 'Mozilla/5.0 (Windows NT 10.0; Win64; x64)', width: 1440 })
    expect(useAppStore().device).toBe('desktop')

    // 手机：iPhone UA
    setActivePinia(createPinia())
    setDeviceEnv({ userAgent: 'Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X)', platform: 'iPhone', width: 390 })
    expect(useAppStore().device).toBe('mobile')

    // 平板：iPad UA
    setActivePinia(createPinia())
    setDeviceEnv({ userAgent: 'Mozilla/5.0 (iPad; CPU OS 17_0 like Mac OS X)', platform: 'MacIntel', maxTouchPoints: 5, width: 1024 })
    expect(useAppStore().device).toBe('tablet')
  })

  it('iPadOS 伪装 Mac 时按多点触控识别为平板', () => {
    setDeviceEnv({
      userAgent: 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15',
      platform: 'MacIntel',
      maxTouchPoints: 5,
      width: 1366
    })
    expect(useAppStore().device).toBe('tablet')
  })

  it('Android 平板（含 Android 不含 Mobile）识别为平板', () => {
    setDeviceEnv({
      userAgent: 'Mozilla/5.0 (Linux; Android 13; SM-X700) AppleWebKit/537.36 Safari/537.36',
      platform: 'Linux armv8l',
      maxTouchPoints: 10,
      width: 1280
    })
    expect(useAppStore().device).toBe('tablet')
  })

  it('已保存的设备偏好优先于自动识别', () => {
    setDeviceEnv({})
    localStorage.setItem('hi_device_mode', 'tablet')
    const app = useAppStore()
    expect(app.device).toBe('tablet')
  })

  it('切换设备形态会持久化并写入 body[data-device]', () => {
    const app = useAppStore()
    app.setDevice('tablet')
    expect(app.device).toBe('tablet')
    expect(localStorage.getItem('hi_device_mode')).toBe('tablet')
    expect(document.body.dataset.device).toBe('tablet')

    app.setDevice('mobile')
    expect(document.body.dataset.device).toBe('mobile')
  })

  it('applyDevice 将当前形态同步到 body，设置面板可开关', () => {
    const app = useAppStore()
    app.device = 'mobile'
    app.applyDevice()
    expect(document.body.dataset.device).toBe('mobile')

    expect(app.settingsOpen).toBe(false)
    app.toggleSettings()
    expect(app.settingsOpen).toBe(true)
    app.toggleSettings()
    expect(app.settingsOpen).toBe(false)
  })
})
