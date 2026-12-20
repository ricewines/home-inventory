<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2 class="page-title">补货清单</h2>
        <div class="page-sub">阈值补货 + 预测补货合并去重；采购按实际数量入库</div>
      </div>
      <van-button size="small" plain icon="replay" @click="load">刷新</van-button>
    </div>

    <div v-if="list.length === 0" class="card empty">
      当前没有需要补货的物品。<br />低于安全库存或按消耗速率预测将耗尽时会出现在这里。
    </div>

    <div v-else class="grid" :class="app.device === 'mobile' ? 'one-col' : 'two-col'">
      <div v-for="r in list" :key="r.itemId" class="item-card">
        <div class="row-between" style="align-items: flex-start">
          <div>
            <div class="item-name">{{ r.name }}</div>
            <div class="item-meta">
              <span class="code-chip">{{ r.locationCode }}</span>
              <span>现有 {{ r.qty }}{{ r.unit }}</span>
            </div>
          </div>
          <div class="row" style="gap: 5px">
            <span v-if="r.sources.includes('threshold')" class="pill pill-danger">低库存</span>
            <span v-if="r.sources.includes('predicted')" class="pill pill-warn">预测将尽</span>
          </div>
        </div>

        <div class="restock-metrics">
          <div>
            <div class="muted">建议补货量</div>
            <b class="mono">{{ r.suggestedQty ?? 0 }} {{ r.unit }}</b>
          </div>
          <div>
            <div class="muted">预计耗尽日</div>
            <b class="mono">{{ r.predictedEmptyDate || '—' }}</b>
          </div>
          <div>
            <div class="muted">剩余天数</div>
            <b class="mono">{{ r.daysLeft != null ? r.daysLeft + ' 天' : '—' }}</b>
          </div>
        </div>

        <div class="row" style="gap: 8px">
          <van-button size="small" type="primary" @click="openPurchase(r)">采购入库</van-button>
          <van-button size="small" plain @click="$router.push(`/items/${r.itemId}/edit`)">查看物品</van-button>
        </div>
      </div>
    </div>

    <!-- 采购入库弹窗 -->
    <van-popup v-model:show="purchaseOpen" position="bottom" round :style="{ maxHeight: '86vh' }">
      <div style="padding: 18px 18px 26px">
        <div class="row-between" style="margin-bottom: 12px">
          <b>采购入库 · {{ current?.name }}</b>
          <button class="icon-btn" type="button" @click="purchaseOpen = false"><van-icon name="cross" /></button>
        </div>

        <div class="muted" style="margin-bottom: 12px">
          建议量 <b>{{ current?.suggestedQty ?? 0 }} {{ current?.unit }}</b>；实际采购可多可少，系统按实际数量入库。
        </div>

        <label class="field-label">实际采购数量（{{ current?.unit }}）</label>
        <van-stepper v-model="actualQty" :min="0.1" :step="1" :decimal-length="1" />

        <div class="row" style="gap: 8px; margin-top: 8px; flex-wrap: wrap">
          <van-button size="mini" plain @click="actualQty = Number(current?.suggestedQty || 1)">= 建议量</van-button>
          <span class="muted">
            较建议量
            <b :style="{ color: diffQty === 0 ? 'var(--muted)' : diffQty > 0 ? 'var(--ok)' : 'var(--warn)' }">
              {{ diffQty > 0 ? '多采 +' + diffQty : diffQty < 0 ? '少采 ' + diffQty : '一致' }}
            </b>
          </span>
        </div>

        <div style="margin-top: 14px">
          <label class="field-label">采购单价（元，选填，自动更新物品单价）</label>
          <van-field v-model="unitPrice" type="number" placeholder="可直接填单价，或用下方计算器" name="unit-price" id="unit-price" autocomplete="off" />
          <div class="calc-panel" style="margin-top: 8px">
            <div class="row" style="gap: 6px; align-items: center; flex-wrap: wrap">
              <span class="muted">总价</span>
              <input v-model="totalPrice" class="mini-input" type="number" placeholder="¥" name="total-price" id="total-price" autocomplete="off" />
              <span class="muted">÷ 实际数量</span>
              <span class="mono">{{ actualQty }}</span>
              <van-button size="mini" type="primary" plain @click="calcUnitPrice">算单价</van-button>
            </div>
            <div v-if="calcResult !== null" class="muted">折算单价 <b class="mono">¥{{ calcResult.toFixed(2) }}</b></div>
          </div>
        </div>

        <div style="margin-top: 12px">
          <label class="field-label">备注</label>
          <van-field v-model="note" placeholder="如：超市促销多买了几提" name="note" id="note" autocomplete="off" />
        </div>

        <van-button block round type="primary" style="margin-top: 16px" :loading="saving" @click="confirmPurchase">
          确认入库 {{ actualQty }} {{ current?.unit }}
        </van-button>
      </div>
    </van-popup>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { showToast } from 'vant'
import { itemApi, restockApi } from '@/api'
import { useAppStore } from '@/stores/app'
import type { RestockItem } from '@/types'

const app = useAppStore()
const list = ref<RestockItem[]>([])

const purchaseOpen = ref(false)
const current = ref<RestockItem | null>(null)
const actualQty = ref(1)
const unitPrice = ref('')
const totalPrice = ref('')
const calcResult = ref<number | null>(null)
const note = ref('')
const saving = ref(false)

const diffQty = computed(() => {
  if (!current.value) return 0
  const d = Number(actualQty.value) - Number(current.value.suggestedQty ?? 0)
  return Math.round(d * 10) / 10
})

function openPurchase(r: RestockItem) {
  current.value = r
  actualQty.value = r.suggestedQty && r.suggestedQty > 0 ? Number(r.suggestedQty) : 1
  unitPrice.value = ''
  totalPrice.value = ''
  calcResult.value = null
  note.value = ''
  purchaseOpen.value = true
}

function calcUnitPrice() {
  const total = Number(totalPrice.value)
  const qty = Number(actualQty.value)
  if (!total || !qty) {
    showToast('请输入总价')
    return
  }
  calcResult.value = total / qty
  unitPrice.value = (total / qty).toFixed(2)
}

async function confirmPurchase() {
  if (!current.value) return
  if (Number(actualQty.value) <= 0) {
    showToast('实际采购数量必须大于 0')
    return
  }
  saving.value = true
  try {
    const res = await itemApi.purchase(current.value.itemId, {
      qty: Number(actualQty.value),
      unitPrice: unitPrice.value ? Number(unitPrice.value) : null,
      note: note.value.trim() || undefined
    })
    purchaseOpen.value = false
    showToast(`已入库 ${res.qtyAdded}，现有 ${res.qtyAfter}`)
    await load()
  } catch (e) {
    showToast((e as Error).message)
  } finally {
    saving.value = false
  }
}

async function load() {
  try {
    list.value = await restockApi.merged()
  } catch (e) {
    showToast((e as Error).message)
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
.restock-metrics {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
  background: #f6faf8;
  border: 1px solid #e3efe9;
  border-radius: 12px;
  padding: 10px 12px;
  font-size: 13px;
}
.mini-input {
  width: 78px;
  height: 30px;
  border: 1px solid var(--line);
  border-radius: 8px;
  padding: 0 8px;
  font-size: 13px;
  outline: none;
  background: #fff;
}
</style>
