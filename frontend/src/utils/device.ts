import type { DeviceMode } from '@/types'

/** 设备识别所需的浏览器环境信息（从 navigator / screen 采集）。 */
export interface DeviceEnv {
  userAgent: string
  platform: string
  maxTouchPoints: number
  screenWidth: number
}

/**
 * 依据浏览器设备信息识别设备形态，而非仅凭窗口宽度。
 * 识别优先级：UA 特征 > 触摸点/平台特征 > 屏幕宽度兜底。
 *
 * 要点：
 * - iPadOS 13+ 的 UA 伪装成 Mac，需用 platform=MacIntel 且 maxTouchPoints>1 识别为平板；
 * - Android 平板 UA 含 Android 但不含 Mobile；Android 手机含 Mobile；
 * - Windows/Mac 桌面 UA 无移动特征，判为桌面。
 */
export function detectDevice(env: DeviceEnv): DeviceMode {
  // 1. 归一化 UA 与平台，转小写便于匹配
  const ua = (env.userAgent || '').toLowerCase()
  const platform = (env.platform || '').toLowerCase()
  const touch = env.maxTouchPoints || 0

  // 2. iPad：UA 明确含 ipad，或 iPadOS 伪装 Mac（MacIntel + 多点触控）
  const isIPad = ua.includes('ipad') || (platform.includes('macintel') && touch > 1)
  // 3. Android 平板：含 android 但不含 mobile（手机 UA 含 mobile）
  const isAndroidTablet = ua.includes('android') && !ua.includes('mobile')
  // 4. 其他平板 UA 关键字
  const isOtherTablet = ua.includes('tablet') || ua.includes('kindle') || ua.includes('silk')

  // 5. 手机：iPhone / 含 mobile 的移动 UA / iPod
  const isMobile = ua.includes('iphone') || ua.includes('ipod') ||
    ua.includes('mobile') || platform.includes('iphone')

  // 6. 判定优先级：平板 > 手机 > 宽度兜底 > 桌面
  if (isIPad || isAndroidTablet || isOtherTablet) return 'tablet'
  if (isMobile) return 'mobile'
  // 7. 无明确 UA 特征时，用屏幕宽度兜底（窄屏手机、中等平板）
  const w = env.screenWidth || 0
  if (w > 0 && w < 768) return 'mobile'
  if (w >= 768 && w < 1180) return 'tablet'
  return 'desktop'
}

/** 从浏览器全局对象采集设备信息，供 detectDevice 使用。 */
export function collectDeviceEnv(): DeviceEnv {
  // 浏览器环境读取 navigator / screen；SSR 或测试缺失时给安全默认值
  const nav = typeof navigator !== 'undefined' ? navigator : null
  const scr = typeof screen !== 'undefined' ? screen : null
  return {
    userAgent: nav?.userAgent || '',
    platform: (nav as unknown as { platform?: string })?.platform || '',
    maxTouchPoints: nav?.maxTouchPoints || 0,
    screenWidth: scr?.width || (typeof window !== 'undefined' ? window.innerWidth : 0)
  }
}
