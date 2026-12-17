<template>
  <router-view />
</template>

<script setup lang="ts">
import { onMounted } from 'vue'
import { useAppStore } from '@/stores/app'

const appStore = useAppStore()

onMounted(() => {
  // 绑定 D 键作为隐藏设置面板入口
  const onKey = (e: KeyboardEvent) => {
    if (e.key.toLowerCase() === 'd' && !(e.target instanceof HTMLInputElement) && !(e.target instanceof HTMLTextAreaElement)) {
      appStore.toggleSettings()
    }
  }
  window.addEventListener('keydown', onKey)
  appStore.applyDevice()
})
</script>

<style>
#app {
  min-height: 100vh;
}
</style>
