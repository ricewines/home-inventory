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
          <input v-model="keyword" placeholder="搜物品 / 品牌 / 条码" @keyup.enter="doSearch" name="keyword" id="keyword" autocomplete="off" />
        </div>
        <button class="icon-btn" type="button" title="待处理提醒（点击查看采购预测并授权桌面通知）" @click="openReminders">
          <van-icon name="bell" size="18" :badge="pendingCount > 0 ? pendingCount : undefined" />
        </button>
        <button class="icon-btn" type="button" title="设置（快捷键 D）" @click="app.settingsOpen = true">
          <van-icon name="setting-o" size="18" />
        </button>
        <button class="icon-btn" type="button" title="退出登录" @click="onLogout">
          <van-icon name="manager-o" size="18" />
        </button>
      </header>

      <router-view />
    </div>

    <!-- 右上角悬浮简易计算器（可展开/收起） -->
    <SimpleCalculator />

    <!-- 手机底部导航：受控索引 + 点击显式跳转。
         不用 route 模式：概览是父路由 "/"，其子页面 matched 都包含 "/"，
         route 模式下「概览」恒为激活态，onClick 判断 active 后跳过跳转，导致回不去概览。 -->
    <van-tabbar :model-value="activeTab" active-color="#1f7a5c" inactive-color="#8a9a92" class="mobile-tabbar">
      <van-tabbar-item
        v-for="(t, i) in mobileTabs"
        :key="t.path"
        :name="i"
        :icon="t.icon"
        @click="onTabClick(t)"
      >{{ t.label }}</van-tabbar-item>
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
import SimpleCalculator from '@/components/SimpleCalculator.vue'
import { useReminderNotifier } from '@/composables/useReminderNotifier'
import type { DeviceMode } from '@/types'

const route = useRoute()
const router = useRouter()
const app = useAppStore()
const auth = useAuthStore()
const keyword = ref('')

// 提醒轮询：登录后每 60 秒拉取 reminder 表，按免打扰配置弹桌面通知或页内提示
const { pendingCount, requestPermission } = useReminderNotifier(computed(() => auth.token))

// 点击顶部铃铛：申请桌面通知权限并跳转采购预测页查看提醒
async function openReminders() {
  app.settingsOpen = false
  await requestPermission()
  router.push('/forecast')
}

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

// 手机底部导航页签（数组顺序即 tabbar 索引）
const mobileTabs = [
  { path: '/', label: '概览', icon: 'home-o' },
  { path: '/items', label: '台账', icon: 'records' },
  { path: '/locations', label: '位置', icon: 'location-o' },
  { path: '/expiry', label: '临期', icon: 'clock-o' },
  { path: '/settings', label: '我的', icon: 'setting-o' }
]

// 当前激活页签索引：概览只精确匹配 "/"；其余按前缀匹配（如 /items/new 归到台账）
const activeTab = computed(() => {
  const p = route.path
  if (p === '/') return 0
  const idx = mobileTabs.findIndex((t) => t.path !== '/' && (p === t.path || p.startsWith(t.path + '/')))
  return idx < 0 ? 0 : idx
})

// 点击底部页签：显式跳转，不再依赖 Vant 的 active 判断，保证任何页面都能回概览
function onTabClick(tab: { path: string; label: string; icon: string }) {
  app.settingsOpen = false
  if (route.path !== tab.path) router.push(tab.path)
}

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
