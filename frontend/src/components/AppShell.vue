<template>
  <div class="shell">
    <!-- 侧边导航：桌面完整 / 平板紧凑 / 手机隐藏 -->
    <aside class="sidebar">
      <div class="brand">
        <div class="brand-mark">库</div>
        <div class="brand-text">
          <b>全屋库存</b>
          <span>找得到 · 用不掉 · 不缺货</span>
        </div>
      </div>

      <nav class="nav">
        <button
          v-for="n in navs"
          :key="n.path"
          class="nav-item"
          :class="{ active: isActive(n.path) }"
          type="button"
          @click="go(n.path)"
        >
          <van-icon :name="n.icon" size="18" />
          <span class="nav-label">{{ n.label }}</span>
        </button>
      </nav>

      <div class="sidebar-foot">
        <button class="user-chip" type="button" title="设置（快捷键 D）" @click="app.settingsOpen = true">
          <span class="avatar">{{ avatarText }}</span>
          <span class="user-meta">
            <b style="display: block; font-size: 13px">{{ auth.displayName || '未登录' }}</b>
            <span style="font-size: 11px; opacity: 0.7">{{ auth.user?.role === 'admin' ? '管理员' : '成员' }}</span>
          </span>
          <van-icon name="setting-o" size="16" style="margin-left: auto" />
        </button>
      </div>
    </aside>

    <div class="main">
      <header class="topbar">
        <span class="topbar-title">{{ pageTitle }}</span>
        <div class="topbar-spacer" />
        <div class="search-inline">
          <van-icon name="search" size="15" color="#6d7f77" />
          <input v-model="keyword" placeholder="搜物品 / 品牌 / 条码" @keyup.enter="doSearch" />
        </div>
        <button class="icon-btn" type="button" title="设置（快捷键 D）" @click="app.settingsOpen = true">
          <van-icon name="setting-o" size="18" />
        </button>
        <button class="icon-btn" type="button" title="退出登录" @click="onLogout">
          <van-icon name="manager-o" size="18" />
        </button>
      </header>

      <router-view />
    </div>

    <!-- 手机底部导航 -->
    <van-tabbar route active-color="#1f7a5c" inactive-color="#8a9a92" class="mobile-tabbar">
      <van-tabbar-item to="/" icon="home-o">概览</van-tabbar-item>
      <van-tabbar-item to="/items" icon="records">台账</van-tabbar-item>
      <van-tabbar-item to="/locations" icon="location-o">位置</van-tabbar-item>
      <van-tabbar-item to="/expiry" icon="clock-o">临期</van-tabbar-item>
      <van-tabbar-item to="/settings" icon="setting-o">我的</van-tabbar-item>
    </van-tabbar>

    <!-- 隐藏设置面板（头像 / 设置按钮 / D 键 打开） -->
    <van-popup v-model:show="app.settingsOpen" position="right" round :style="{ height: '100%' }">
      <div style="padding: 20px; display: flex; flex-direction: column; gap: 18px; height: 100%">
        <div class="row-between">
          <b style="font-size: 16px">设置面板</b>
          <button class="icon-btn" type="button" @click="app.settingsOpen = false">
            <van-icon name="cross" />
          </button>
        </div>

        <div>
          <div class="field-label">设备形态预览</div>
          <div class="row" style="gap: 8px">
            <van-button
              v-for="m in devices"
              :key="m.value"
              size="small"
              :type="app.device === m.value ? 'primary' : 'default'"
              @click="app.setDevice(m.value)"
            >{{ m.label }}</van-button>
          </div>
          <div class="muted" style="margin-top: 6px">仅影响本机布局展示，可随时切换。</div>
        </div>

        <div>
          <div class="field-label">当前账号</div>
          <div class="card" style="padding: 12px; box-shadow: none">
            <div class="row-between">
              <div>
                <b>{{ auth.displayName || auth.user?.username }}</b>
                <div class="muted">{{ auth.user?.username }} · {{ auth.user?.role === 'admin' ? '管理员' : '成员' }}</div>
              </div>
              <span class="pill" :class="auth.deviceTrusted ? 'pill-ok' : 'pill-muted'">
                {{ auth.deviceTrusted ? '本机已信任' : '未信任本机' }}
              </span>
            </div>
          </div>
        </div>

        <div class="row" style="gap: 8px; flex-wrap: wrap">
          <van-button size="small" plain type="primary" @click="goSettings">设置与反馈</van-button>
          <van-button size="small" plain @click="toggleTrust">{{ auth.deviceTrusted ? '取消本机信任' : '信任本机免登录' }}</van-button>
          <van-button size="small" type="danger" plain @click="onLogout">退出登录</van-button>
        </div>

        <div class="muted" style="margin-top: auto">提示：按 D 键可快速打开本面板。</div>
      </div>
    </van-popup>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showToast } from 'vant'
import { useAppStore } from '@/stores/app'
import { useAuthStore } from '@/stores/auth'
import type { DeviceMode } from '@/types'

const route = useRoute()
const router = useRouter()
const app = useAppStore()
const auth = useAuthStore()
const keyword = ref('')

const devices: Array<{ label: string; value: DeviceMode }> = [
  { label: '电脑', value: 'desktop' },
  { label: '平板', value: 'tablet' },
  { label: '手机', value: 'mobile' }
]

const navs = [
  { path: '/', label: '概览', icon: 'home-o' },
  { path: '/items', label: '物品台账', icon: 'records' },
  { path: '/locations', label: '五级位置', icon: 'location-o' },
  { path: '/expiry', label: '临期看板', icon: 'clock-o' },
  { path: '/forecast', label: '采购预测', icon: 'chart-trending-o' },
  { path: '/restock', label: '补货清单', icon: 'shopping-cart-o' },
  { path: '/settings', label: '设置与反馈', icon: 'setting-o' }
]

const pageTitle = computed(() => (route.meta.title as string) || '家庭全屋库存')
const avatarText = computed(() => (auth.displayName || '访').slice(0, 1))

function isActive(path: string) {
  if (path === '/') return route.path === '/'
  return route.path === path || route.path.startsWith(path + '/')
}

function go(path: string) {
  app.settingsOpen = false
  router.push(path)
}

function goSettings() {
  app.settingsOpen = false
  router.push('/settings')
}

function doSearch() {
  const kw = keyword.value.trim()
  if (!kw) return
  router.push({ path: '/items', query: { keyword: kw } })
}

async function toggleTrust() {
  try {
    if (auth.deviceTrusted) {
      await auth.untrustThisDevice()
      showToast('已取消本机免登录')
    } else {
      await auth.trustThisDevice('本机')
      showToast('已信任本机，下次免登录')
    }
  } catch (e) {
    showToast((e as Error).message)
  }
}

async function onLogout() {
  await auth.logout()
  app.settingsOpen = false
  router.replace('/login')
}
</script>
