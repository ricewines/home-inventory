<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2 class="page-title">全屋概览</h2>
        <div class="page-sub">今天 {{ today }} · 一眼看清临期、缺货与资产</div>
      </div>
      <div class="row wrap">
        <van-button size="small" type="primary" icon="plus" @click="$router.push('/items/new')">新增物品</van-button>
        <van-button size="small" plain icon="search" @click="$router.push('/items')">查东西</van-button>
      </div>
    </div>

    <div class="grid grid-4" style="margin-bottom: 16px">
      <div class="stat-card">
        <div class="stat-label"><van-icon name="clock-o" /> 临期/过期</div>
        <div class="stat-value" :style="{ color: expiryTotal ? 'var(--danger)' : 'var(--ok)' }">{{ expiryTotal }}</div>
        <div class="stat-hint">紧急 {{ board?.urgent.length || 0 }} · 临期 {{ board?.warn.length || 0 }}</div>
      </div>
      <div class="stat-card">
        <div class="stat-label"><van-icon name="shopping-cart-o" /> 待补货</div>
        <div class="stat-value">{{ restock.length }}</div>
        <div class="stat-hint">含预测与低库存合并去重</div>
      </div>
      <div class="stat-card">
        <div class="stat-label"><van-icon name="chart-trending-o" /> 预测将耗尽</div>
        <div class="stat-value" :style="{ color: predicted.length ? 'var(--warn)' : 'var(--ok)' }">{{ predicted.length }}</div>
        <div class="stat-hint">按消耗速率预测</div>
      </div>
      <div class="stat-card">
        <div class="stat-label"><van-icon name="gold-coin-o" /> 当前估值</div>
        <div class="stat-value">¥{{ formatMoney(assets?.totalValue || 0) }}</div>
        <div class="stat-hint">{{ assets?.itemCount || 0 }} 件在册 · 原值 ¥{{ formatMoney(assets?.originalValue || 0) }}</div>
      </div>
    </div>

    <div class="grid grid-2">
      <div class="card">
        <div class="card-title">
          <span>优先处理 · 临期与过期</span>
          <van-button size="mini" plain type="primary" @click="$router.push('/expiry')">全部</van-button>
        </div>
        <div v-if="urgentList.length === 0" class="empty">暂无临期物品，效期管理得很好。</div>
        <div v-for="it in urgentList" :key="it.id" class="row-between" style="padding: 9px 0; border-bottom: 1px solid var(--line)">
          <div>
            <b style="font-size: 14px">{{ it.name }}</b>
            <div class="item-meta">
              <span class="code-chip">{{ it.locationCode }}</span>
              <span>剩余 {{ it.qty }}{{ it.unit }}</span>
            </div>
          </div>
          <span class="pill" :class="it.expiryStatus === 'expired' ? 'pill-danger' : 'pill-warn'">
            {{ expiryText(it) }}
          </span>
        </div>
      </div>

      <div class="card">
        <div class="card-title">
          <span>采购预测 · 快要用完</span>
          <van-button size="mini" plain type="primary" @click="$router.push('/forecast')">全部</van-button>
        </div>
        <div v-if="predictedList.length === 0" class="empty">暂无预测将耗尽的物品。</div>
        <div v-for="f in predictedList" :key="f.itemId" class="row-between" style="padding: 9px 0; border-bottom: 1px solid var(--line)">
          <div>
            <b style="font-size: 14px">{{ f.name }}</b>
            <div class="item-meta">
              <span class="code-chip">{{ f.locationCode }}</span>
              <span>日耗 {{ f.dailyRate }} · 剩 {{ f.qty }}{{ f.unit }}</span>
            </div>
          </div>
          <span class="pill pill-warn">还有 {{ f.daysLeft }} 天</span>
        </div>
      </div>
    </div>

    <div class="card" style="margin-top: 14px">
      <div class="card-title">
        <span>分类资产分布</span>
        <span class="muted">按当前估值</span>
      </div>
      <div v-if="!assets?.byCategory?.length" class="empty">暂无资产数据，先登记带单价的物品吧。</div>
      <div v-for="c in assets?.byCategory || []" :key="c.category" style="padding: 8px 0">
        <div class="row-between" style="font-size: 13px">
          <span>{{ c.category }} <span class="muted">· {{ c.count }} 件</span></span>
          <b class="mono">¥{{ formatMoney(c.value) }}</b>
        </div>
        <div class="bar"><i :style="{ width: barWidth(c.value) }" /></div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { showToast } from 'vant'
import { restockApi, systemApi, consumptionApi } from '@/api'
import type { AssetSummary, ExpiryBoard, Forecast, Item, RestockItem } from '@/types'

const today = new Date().toLocaleDateString('zh-CN', { month: 'long', day: 'numeric', weekday: 'long' })
const board = ref<ExpiryBoard | null>(null)
const assets = ref<AssetSummary | null>(null)
const restock = ref<RestockItem[]>([])
const forecasts = ref<Forecast[]>([])

const expiryTotal = computed(() => {
  if (!board.value) return 0
  return board.value.expired.length + board.value.urgent.length + board.value.warn.length
})

const urgentList = computed<Item[]>(() => {
  if (!board.value) return []
  return [...board.value.expired, ...board.value.urgent, ...board.value.warn].slice(0, 5)
})

const predicted = computed(() => forecasts.value.filter((f) => f.status === 'predicted'))
const predictedList = computed(() => predicted.value.slice(0, 5))

function expiryText(it: Item) {
  if (it.expiryStatus === 'expired') return `已过期 ${Math.abs(it.daysLeft || 0)} 天`
  return it.daysLeft === 0 ? '今天到期' : `${it.daysLeft} 天后到期`
}

function formatMoney(v: number) {
  return Number(v || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

function barWidth(v: number) {
  const total = assets.value?.totalValue || 1
  return Math.max(3, Math.min(100, (v / total) * 100)) + '%'
}

async function load() {
  try {
    const [b, a, r, f] = await Promise.all([
      systemApi.expiryBoard(),
      systemApi.assets(),
      restockApi.merged(),
      consumptionApi.board()
    ])
    board.value = b
    assets.value = a
    restock.value = r
    forecasts.value = f
  } catch (e) {
    showToast((e as Error).message)
  }
}

onMounted(load)
</script>

<style scoped>
.bar {
  height: 6px;
  background: #eef3f0;
  border-radius: 999px;
  margin-top: 6px;
  overflow: hidden;
}

.bar i {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: linear-gradient(90deg, #43c08f, #1f7a5c);
}
</style>
