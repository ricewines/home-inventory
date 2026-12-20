import { defineStore } from 'pinia'
import { ref } from 'vue'
import type { DeviceMode } from '@/types'
import { collectDeviceEnv, detectDevice } from '@/utils/device'

const MODE_KEY = 'hi_device_mode'

/**
 * 依据浏览器设备信息（UA/平台/触摸点）识别设备形态，而非仅凭窗口宽度。
 * 打印采集到的设备信息与识别结果，便于定位"没有识别到平板"类反馈。
 */
function guessDevice(): DeviceMode {
  const env = collectDeviceEnv()
  const mode: DeviceMode = detectDevice(env)
  // 打印设备信息日志：UA、平台、触摸点、屏幕宽度与最终判定
  console.info('[设备识别] 浏览器信息：', {
    userAgent: env.userAgent,
    platform: env.platform,
    maxTouchPoints: env.maxTouchPoints,
    screenWidth: env.screenWidth
  }, '→ 判定设备形态：', mode)
  return mode
}

export const useAppStore = defineStore('app', () => {
  const saved = localStorage.getItem(MODE_KEY) as DeviceMode | null
  const device = ref<DeviceMode>(saved || guessDevice())
  const settingsOpen = ref(false)
  const globalKeyword = ref('')

  function applyDevice() {
    document.body.dataset.device = device.value
  }

  function setDevice(mode: DeviceMode) {
    device.value = mode
    localStorage.setItem(MODE_KEY, mode)
    applyDevice()
  }

  function toggleSettings() {
    settingsOpen.value = !settingsOpen.value
  }

  return { device, settingsOpen, globalKeyword, applyDevice, setDevice, toggleSettings }
})
