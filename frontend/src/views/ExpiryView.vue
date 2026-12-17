<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2 class="page-title">临期看板</h2>
        <div class="page-sub">已过期 {{ board?.expired.length || 0 }} · 紧急 {{ board?.urgent.length || 0 }} · 临期 {{ board?.warn.length || 0 }}</div>
      </div>
      <van-button size="small" plain icon="replay" @click="load">刷新</van-button>
    </div>

    <van-tabs v-model:active="activeTab" color="#1f7a5c" sticky>
      <van-tab :title="`已过期 (${board?.expired.length || 0})`" name="expired" />
      <van-tab :title="`紧急 (${board?.urgent.length || 0})`" name="urgent" />
      <van-tab :title="`临期 (${board?.warn.length || 0})`" name="warn" />
    </van-tabs>

    <div v-if="list.length === 0" class="empty" style="margin-top: 16px">这一栏是空的，继续保持。</div>

    <div class="grid" :class="app.device === 'mobile' ? 'one-col' : 'two-col'" style="margin-top: 14px">
      <div v-for="it in list" :key="it.id" class="item-card">
        <div class="row-between" style="align-items: flex-start">
          <div>
            <div class="item-name">{{ it.name }}</div>
            <div class="item-meta">
              <span class="code-chip">{{ it.locationCode }}</span>
              <span>到期日 {{ it.expiryDate }}</span>
              <span>剩余 {{ it.qty }}{{ it.unit }}</span>
            </div>
          </div>
          <span class="pill" :class="it.expiryStatus === 'expired' ? 'pill-danger' : 'pill-warn'">
            {{ statusText(it) }}
          </span>
        </div>

        <div class="row wrap" style="gap: 8px">
          <van-button size="small" type="primary" plain :loading="busyId === it.id" @click="handle(it, 'used')">
            已用 1{{ it.unit }}
          </van-button>
          <van-button size="small" plain :loading="busyId === it.id" @click="handle(it, 'discarded')">
            丢弃剩余
          </van-button>
          <van-button size="small" plain @click="handle(it, 'deferred')">延期</van-button>
        </div>
      </div>
    </div>

    <div v-if="board" class="muted" style="margin-top: 16px">
      共 {{ board.totalActive }} 件在用物品，其中 {{ board.untrackedCount }} 件未登记效期（不参与临期计算）。
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { showToast } from 'vant'
import { itemApi, systemApi } from '@/api'
import { useAppStore } from '@/stores/app'
import type { ExpiryBoard, Item } from '@/types'

const app = useAppStore()
const board = ref<ExpiryBoard | null>(null)
const activeTab = ref<keyof Pick<ExpiryBoard, 'expired' | 'urgent' | 'warn'>>('expired')
const busyId = ref<number | null>(null)

const list = computed<Item[]>(() => {
  if (!board.value) return []
  return board.value[activeTab.value] || []
})

function statusText(it: Item) {
  if (it.expiryStatus === 'expired') return `已过期 ${Math.abs(it.daysLeft || 0)} 天`
  if (it.daysLeft === 0) return '今天到期'
  return `还剩 ${it.daysLeft} 天`
}

async function load() {
  try {
    board.value = await systemApi.expiryBoard()
    // 默认跳到第一个非空分组，减少空屏
    if (board.value.expired.length === 0 && board.value.urgent.length > 0) activeTab.value = 'urgent'
    else if (board.value.expired.length === 0 && board.value.urgent.length === 0 && board.value.warn.length > 0) activeTab.value = 'warn'
  } catch (e) {
    showToast((e as Error).message)
  }
}

async function handle(it: Item, action: 'used' | 'discarded' | 'deferred') {
  busyId.value = it.id
  try {
    if (action === 'used') {
      await itemApi.handleExpiry(it.id, 'used', 1)
      showToast('已记出库 1' + it.unit)
    } else if (action === 'discarded') {
      await itemApi.handleExpiry(it.id, 'discarded')
      showToast('已丢弃并记报废')
    } else {
      await itemApi.handleExpiry(it.id, 'deferred')
      showToast('已标记延期处理')
    }
    await load()
  } catch (e) {
    showToast((e as Error).message)
  } finally {
    busyId.value = null
  }
}

onMounted(load)
</script>

<style scoped>
.two-col {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}
.one-col {
  grid-template-columns: minmax(0, 1fr);
}
</style>
