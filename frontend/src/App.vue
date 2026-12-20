<template>
  <router-view />
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted } from 'vue'
import { useAppStore } from '@/stores/app'
import { observeFormA11y } from '@/utils/formA11y'

const appStore = useAppStore()
let stopFormA11y: (() => void) | null = null

onMounted(() => {
  // 补齐表单控件缺失的 id / name / autocomplete（含 van-stepper 内部 input 与动态弹窗）
  stopFormA11y = observeFormA11y()

  // 绑定 D 键作为隐藏设置面板入口
  const onKey = (e: KeyboardEvent) => {
    // 部分键盘事件（输入法组合、无障碍工具、合成事件）e.key 可能为 undefined，需防空保护
    const key = (e.key || '').toLowerCase()
    if (key === 'd' && !(e.target instanceof HTMLInputElement) && !(e.target instanceof HTMLTextAreaElement)) {
      appStore.toggleSettings()
    }
  }
  window.addEventListener('keydown', onKey)
  appStore.applyDevice()
})

onBeforeUnmount(() => {
  // 卸载时停止 DOM 监听，避免重复观察
  stopFormA11y?.()
})
</script>

<style>
#app {
  min-height: 100vh;
}
</style>
