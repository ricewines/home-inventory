import { describe, expect, it } from 'vitest'
import { detectDevice, type DeviceEnv } from '@/utils/device'

/** 构造设备环境，缺省桌面。 */
function env(patch: Partial<DeviceEnv> = {}): DeviceEnv {
  return {
    userAgent: 'Mozilla/5.0 (Windows NT 10.0; Win64; x64)',
    platform: 'Win32',
    maxTouchPoints: 0,
    screenWidth: 1440,
    ...patch
  }
}

describe('设备识别（依据浏览器设备信息）', () => {
  it('桌面 UA 识别为 desktop', () => {
    expect(detectDevice(env())).toBe('desktop')
    expect(detectDevice(env({
      userAgent: 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15',
      platform: 'MacIntel', maxTouchPoints: 0
    }))).toBe('desktop')
  })

  it('iPhone UA 识别为 mobile', () => {
    expect(detectDevice(env({
      userAgent: 'Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 Mobile/15E148',
      platform: 'iPhone', maxTouchPoints: 5, screenWidth: 390
    }))).toBe('mobile')
  })

  it('iPad UA 识别为 tablet', () => {
    expect(detectDevice(env({
      userAgent: 'Mozilla/5.0 (iPad; CPU OS 17_0 like Mac OS X) AppleWebKit/605.1.15',
      platform: 'MacIntel', maxTouchPoints: 5, screenWidth: 1024
    }))).toBe('tablet')
  })

  it('iPadOS 13+ 伪装 Mac（MacIntel + 多点触控）识别为 tablet', () => {
    expect(detectDevice(env({
      userAgent: 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15',
      platform: 'MacIntel', maxTouchPoints: 5, screenWidth: 1366
    }))).toBe('tablet')
  })

  it('Android 手机与平板区分', () => {
    // 手机：含 Mobile
    expect(detectDevice(env({
      userAgent: 'Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 Mobile Safari/537.36',
      platform: 'Linux armv8l', maxTouchPoints: 5, screenWidth: 412
    }))).toBe('mobile')
    // 平板：不含 Mobile
    expect(detectDevice(env({
      userAgent: 'Mozilla/5.0 (Linux; Android 13; SM-X700) AppleWebKit/537.36 Safari/537.36',
      platform: 'Linux armv8l', maxTouchPoints: 10, screenWidth: 1280
    }))).toBe('tablet')
  })

  it('无 UA 特征时按屏幕宽度兜底', () => {
    expect(detectDevice(env({ userAgent: '', platform: '', maxTouchPoints: 0, screenWidth: 400 }))).toBe('mobile')
    expect(detectDevice(env({ userAgent: '', platform: '', maxTouchPoints: 0, screenWidth: 900 }))).toBe('tablet')
    expect(detectDevice(env({ userAgent: '', platform: '', maxTouchPoints: 0, screenWidth: 1600 }))).toBe('desktop')
  })
})
