import { beforeEach, describe, expect, it } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useAppStore } from '@/stores/app'

function setWidth(width: number) {
  Object.defineProperty(window, 'innerWidth', { configurable: true, value: width })
}

describe('应用外壳状态（设备形态与设置面板）', () => {
  beforeEach(() => {
    localStorage.clear()
    document.body.dataset.device = ''
    setWidth(1440)
    setActivePinia(createPinia())
  })

  it('未保存偏好时按窗口宽度推断设备形态', () => {
    setWidth(1440)
    expect(useAppStore().device).toBe('desktop')

    setActivePinia(createPinia())
    setWidth(1024)
    expect(useAppStore().device).toBe('tablet')

    setActivePinia(createPinia())
    setWidth(390)
    expect(useAppStore().device).toBe('mobile')
  })

  it('已保存的设备偏好优先于宽度推断', () => {
    setWidth(1440)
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
