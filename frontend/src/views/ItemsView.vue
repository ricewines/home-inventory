<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2 class="page-title">物品台账</h2>
        <div class="page-sub">共 {{ total }} 件物品 · 按位置编码定位</div>
      </div>
      <van-button size="small" type="primary" icon="plus" @click="$router.push('/items/new')">新增物品</van-button>
    </div>

    <div class="card" style="padding: 12px; margin-bottom: 14px">
      <div class="row wrap" style="gap: 8px">
        <van-field
          v-model="filters.keyword"
          placeholder="搜名称 / 品牌 / 型号 / 条码"
          left-icon="search"
          clearable
          style="flex: 1; min-width: 180px; padding: 6px 10px; background: #f4f8f6; border-radius: 10px"
          @keyup.enter="load(1)"
          @clear="load(1)"
        />
        <select v-model="filters.categoryId" class="select" @change="load(1)">
          <option value="">全部分类</option>
          <option v-for="c in categories" :key="c.id" :value="String(c.id)">{{ c.name }}</option>
        </select>
        <select v-model="filters.status" class="select" @change="load(1)">
          <option value="">在用</option>
          <option value="archived">已归档</option>
        </select>
        <van-button size="small" type="primary" plain @click="load(1)">筛选</van-button>
      </div>
    </div>

    <div v-if="loading" class="empty">加载中…</div>
    <div v-else-if="items.length === 0" class="empty">
      没有找到物品。<br />
      <van-button size="small" type="primary" plain style="margin-top: 10px" @click="$router.push('/items/new')">登记第一件</van-button>
    </div>
    <div v-else class="grid" :class="gridClass">
      <div v-for="it in items" :key="it.id" class="item-card">
        <div class="row-between" style="align-items: flex-start">
          <div style="min-width: 0">
            <div class="item-name">{{ it.name }}</div>
            <div class="item-meta">
              <span class="code-chip">{{ it.locationCode }}</span>
              <span v-if="it.brand">{{ it.brand }}</span>
              <span v-if="it.model">{{ it.model }}</span>
            </div>
          </div>
          <div style="text-align: right; flex: none">
            <div class="mono" style="font-size: 18px; font-weight: 700">{{ it.qty }}<span style="font-size: 12px; font-weight: 500">{{ it.unit }}</span></div>
            <span v-if="it.stockStatus === 'low'" class="pill pill-danger">低于安全线</span>
          </div>
        </div>

        <div class="row wrap" style="gap: 6px">
          <span v-if="it.expiryStatus && it.expiryStatus !== 'normal' && it.expiryStatus !== 'untracked'" class="pill"
                :class="it.expiryStatus === 'expired' ? 'pill-danger' : 'pill-warn'">
            {{ expiryLabel(it) }}
          </span>
          <span v-if="it.expiryDate && it.expiryStatus === 'normal'" class="pill pill-ok">效期正常</span>
          <span v-if="it.stockStatus === 'low' && it.suggestedQty" class="pill pill-info">建议补 {{ it.suggestedQty }}</span>
          <span v-if="it.currentValue != null" class="pill pill-muted">估值 ¥{{ it.currentValue }}</span>
        </div>

        <div class="row" style="gap: 8px; margin-top: 2px">
          <van-button size="small" type="primary" plain @click="openStock(it)">领用/盘点</van-button>
          <van-button size="small" plain @click="$router.push(`/items/${it.id}/edit`)">编辑</van-button>
          <van-button size="small" plain @click="showTxns(it)">流水</van-button>
          <van-button size="small" plain type="danger" style="margin-left: auto" @click="onArchive(it)">删除</van-button>
        </div>
      </div>
    </div>

    <div v-if="total > size" class="row" style="justify-content: center; margin-top: 18px">
      <van-pagination v-model="page" :total-items="total" :items-per-page="size" mode="simple" @change="load()" />
    </div>

    <!-- 领用 / 盘点 弹窗 -->
    <van-popup v-model:show="stockOpen" position="bottom" round :style="{ maxHeight: '82vh' }">
      <div style="padding: 18px 18px 26px">
        <div class="row-between" style="margin-bottom: 12px">
          <b>库存变动 · {{ stockItem?.name }}</b>
          <button class="icon-btn" type="button" @click="stockOpen = false"><van-icon name="cross" /></button>
        </div>
        <div class="muted" style="margin-bottom: 10px">当前库存：{{ stockItem?.qty }} {{ stockItem?.unit }}</div>
        <div class="row" style="gap: 8px; margin-bottom: 12px">
          <van-button size="small" :type="stockMode === 'use' ? 'primary' : 'default'" @click="stockMode = 'use'">领用出库</van-button>
          <van-button size="small" :type="stockMode === 'count' ? 'primary' : 'default'" @click="stockMode = 'count'">盘点校准</van-button>
        </div>

        <template v-if="stockMode === 'use'">
          <label class="field-label">领用数量（{{ stockItem?.unit }}）</label>
          <van-stepper v-model="useQty" :min="0.1" :step="1" :decimal-length="1" />
          <div class="muted" style="margin-top: 8px">领用后预计剩余：{{ Math.max(0, (stockItem?.qty || 0) - useQty) }} {{ stockItem?.unit }}</div>
        </template>
        <template v-else>
          <label class="field-label">盘点实际剩余数量（{{ stockItem?.unit }}）</label>
          <van-stepper v-model="countQty" :min="0" :step="1" :decimal-length="1" />
          <div class="muted" style="margin-top: 8px">系统将按差额自动补记出库/入库流水。</div>
        </template>

        <div style="margin-top: 12px">
          <van-field v-model="stockNote" placeholder="备注（选填，如：日常领用）" style="background: #f4f8f6; border-radius: 10px; padding: 8px 12px" />
        </div>
        <van-button block round type="primary" style="margin-top: 14px" :loading="saving" @click="submitStock">
          确认{{ stockMode === 'use' ? '领用' : '盘点' }}
        </van-button>
      </div>
    </van-popup>

    <!-- 流水抽屉 -->
    <van-popup v-model:show="txnOpen" position="right" round :style="{ width: 'min(420px, 92vw)', height: '100%' }">
      <div style="padding: 18px; height: 100%; display: flex; flex-direction: column">
        <div class="row-between" style="margin-bottom: 12px">
          <b>库存流水 · {{ txnItem?.name }}</b>
          <button class="icon-btn" type="button" @click="txnOpen = false"><van-icon name="cross" /></button>
        </div>
        <div v-if="txns.length === 0" class="empty">暂无流水</div>
        <div style="overflow: auto; flex: 1">
          <div v-for="t in txns" :key="t.id" class="row-between" style="padding: 10px 0; border-bottom: 1px solid var(--line)">
            <div>
              <span class="pill" :class="deltaClass(t)">{{ txnLabel(t.txnType) }} {{ t.qtyDelta > 0 ? '+' : '' }}{{ t.qtyDelta }}</span>
              <div class="muted" style="margin-top: 3px">{{ t.note || '—' }}</div>
            </div>
            <div style="text-align: right">
              <div class="mono" style="font-size: 13px">→ {{ t.qtyAfter }}</div>
              <div class="muted" style="font-size: 11px">{{ formatTime(t.createdAt) }}</div>
            </div>
          </div>
        </div>
      </div>
    </van-popup>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { showConfirmDialog, showToast } from 'vant'
import { itemApi, systemApi } from '@/api'
import { useAppStore } from '@/stores/app'
import type { Category, Item, StockTxn } from '@/types'

const route = useRoute()
const app = useAppStore()

const items = ref<Item[]>([])
const categories = ref<Category[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(24)
const loading = ref(false)
const filters = reactive({
  keyword: (route.query.keyword as string) || '',
  categoryId: '',
  status: ''
})

const gridClass = computed(() => (app.device === 'mobile' ? 'grid-1' : 'grid-2'))

const stockOpen = ref(false)
const stockItem = ref<Item | null>(null)
const stockMode = ref<'use' | 'count'>('use')
const useQty = ref(1)
const countQty = ref(0)
const stockNote = ref('')
const saving = ref(false)

const txnOpen = ref(false)
const txnItem = ref<Item | null>(null)
const txns = ref<StockTxn[]>([])

async function load(resetPage?: number) {
  if (resetPage) page.value = resetPage
  loading.value = true
  try {
    const res = await itemApi.list({
      keyword: filters.keyword || undefined,
      categoryId: filters.categoryId || undefined,
      status: filters.status || undefined,
      page: page.value,
      size: size.value
    })
    items.value = res.items
    total.value = res.total
  } catch (e) {
    showToast((e as Error).message)
  } finally {
    loading.value = false
  }
}

function expiryLabel(it: Item) {
  if (it.expiryStatus === 'expired') return `已过期 ${Math.abs(it.daysLeft || 0)} 天`
  if (it.daysLeft === 0) return '今天到期'
  return `${it.daysLeft} 天后到期`
}

function openStock(it: Item) {
  stockItem.value = it
  stockMode.value = 'use'
  useQty.value = 1
  countQty.value = it.qty
  stockNote.value = ''
  stockOpen.value = true
}

async function submitStock() {
  if (!stockItem.value) return
  saving.value = true
  try {
    if (stockMode.value === 'use') {
      await itemApi.adjustStock(stockItem.value.id, { delta: -Number(useQty.value), txnType: 'out', note: stockNote.value || '日常领用' })
    } else {
      await itemApi.adjustStock(stockItem.value.id, { qtyAfter: Number(countQty.value), note: stockNote.value || '盘点校准' })
    }
    stockOpen.value = false
    showToast('库存已更新')
    await load()
  } catch (e) {
    showToast((e as Error).message)
  } finally {
    saving.value = false
  }
}

async function showTxns(it: Item) {
  txnItem.value = it
  txnOpen.value = true
  try {
    txns.value = await itemApi.txns(it.id)
  } catch (e) {
    showToast((e as Error).message)
  }
}

async function onArchive(it: Item) {
  try {
    await showConfirmDialog({ title: '删除物品', message: `确认删除「${it.name}」？删除后不再出现在台账与看板中。` })
    await itemApi.archive(it.id)
    showToast('已删除')
    await load()
  } catch (e) {
    if (e !== 'cancel' && e instanceof Error) showToast(e.message)
  }
}

function txnLabel(t: string) {
  return ({ in: '入库', out: '出库', scrap: '报废', return: '归还', loan_out: '借出' } as Record<string, string>)[t] || t
}
function deltaClass(t: StockTxn) {
  if (t.txnType === 'scrap') return 'pill-danger'
  return t.qtyDelta >= 0 ? 'pill-ok' : 'pill-warn'
}
function formatTime(s: string) {
  return (s || '').replace('T', ' ').slice(0, 16)
}

onMounted(async () => {
  try {
    categories.value = await systemApi.categories()
  } catch {
    // 分类加载失败不阻断主流程
  }
  await load()
})
</script>

<style scoped>
.select {
  height: 34px;
  border: 1px solid var(--line);
  border-radius: 10px;
  background: #fff;
  padding: 0 8px;
  font-size: 13px;
  color: var(--text);
  outline: none;
}

.grid-1 {
  grid-template-columns: minmax(0, 1fr);
}
</style>
