import { defineStore } from 'pinia'
import { ref } from 'vue'
import type { DeviceMode } from '@/types'

const MODE_KEY = 'hi_device_mode'

function guessDevice(): DeviceMode {
  const w = window.innerWidth
  if (w < 768) return 'mobile'
  if (w < 1180) return 'tablet'
  return 'desktop'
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
