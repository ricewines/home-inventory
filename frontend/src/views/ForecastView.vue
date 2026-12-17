<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2 class="page-title">采购预测</h2>
        <div class="page-sub">按消耗速率 R 估算耗尽时间，剩 ≤ 提前量 L 时提醒采购</div>
      </div>
      <div class="row wrap" style="gap: 8px">
        <van-button size="small" type="primary" plain :loading="recalcing" @click="recalc">立即巡检重算</van-button>
        <van-button size="small" plain @click="load">刷新</van-button>
      </div>
    </div>

    <van-tabs v-model:active="tab" color="#1f7a5c" sticky>
      <van-tab :title="`待采购 (${count('predicted')})`" name="predicted" />
      <van-tab :title="`正常 (${count('normal')})`" name="normal" />
      <van-tab :title="`样本不足 (${count('insufficient')})`" name="insufficient" />
      <van-tab :title="`无消耗 (${count('idle')})`" name="idle" />
    </van-tabs>

    <div v-if="visible.length === 0" class="empty" style="margin-top: 16px">这一栏暂时没有物品。</div>

    <div class="grid" :class="app.device === 'mobile' ? 'one-col' : 'two-col'" style="margin-top: 14px">
      <div v-for="f in visible" :key="f.itemId" class="item-card">
        <div class="row-between" style="align-items: flex-start">
          <div>
            <div class="item-name">{{ f.name }}</div>
            <div class="item-meta">
              <span class="code-chip">{{ f.locationCode }}</span>
              <span>库存 {{ f.qty }}{{ f.unit }}</span>
              <span>样本 {{ f.sampleCount ?? 0 }} 次 / 窗内 {{ f.windowDays ?? 0 }} 天</span>
            </div>
          </div>
          <span class="pill" :class="statusClass(f.status)">{{ statusLabel(f.status) }}</span>
        </div>

        <div class="forecast-metrics">
          <div>
            <div class="muted">消耗速率 R</div>
            <b class="mono">{{ f.dailyRate ?? 0 }}</b>
            <span class="muted"> {{ f.unit }}/天</span>
          </div>
          <div>
            <div class="muted">预计可再用</div>
            <b class="mono">{{ f.daysLeft != null ? f.daysLeft + ' 天' : '—' }}</b>
          </div>
          <div>
            <div class="muted">预计耗尽日</div>
            <b class="mono">{{ f.predictedEmptyDate || '—' }}</b>
          </div>
          <div>
            <div class="muted">建议补货量</div>
            <b class="mono">{{ f.suggestedQty ?? 0 }} {{ f.unit }}</b>
          </div>
        </div>

        <div v-if="f.reason" class="muted">{{ f.reason }}</div>

        <div class="row wrap" style="gap: 8px">
          <van-button v-if="f.status === 'predicted'" size="small" type="primary" plain @click="onHandle(f, 'purchased')">
            标记已采购
          </van-button>
          <van-button v-if="f.status === 'predicted'" size="small" plain @click="onHandle(f, 'ignored')">忽略</van-button>
          <van-button size="small" plain @click="openAlert(f)">提醒提前量：{{ f.alertDays ?? '-' }} 天</van-button>
        </div>
      </div>
    </div>

    <van-popup v-model:show="alertOpen" position="bottom" round>
      <div style="padding: 18px 18px 26px">
        <div class="row-between" style="margin-bottom: 12px">
          <b>单品提醒提前量 · {{ alertItem?.name }}</b>
          <button class="icon-btn" type="button" @click="alertOpen = false"><van-icon name="cross" /></button>
        </div>
        <div class="muted" style="margin-bottom: 10px">
          剩余天数 ≤ 该值时进入“待采购”。留空（0）表示使用全局默认提前量。
        </div>
        <van-stepper v-model="alertDays" :min="0" :max="90" :step="1" />
        <van-button block round type="primary" style="margin-top: 14px" :loading="savingAlert" @click="saveAlert">
          保存并重算
        </van-button>
      </div>
    </van-popup>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { showToast } from 'vant'
import { consumptionApi } from '@/api'
import { useAppStore } from '@/stores/app'
import type { Forecast } from '@/types'

const app = useAppStore()
const list = ref<Forecast[]>([])
const tab = ref<Forecast['status']>('predicted')
const recalcing = ref(false)

const alertOpen = ref(false)
const alertItem = ref<Forecast | null>(null)
const alertDays = ref(7)
const savingAlert = ref(false)

const visible = computed(() => list.value.filter((f) => f.status === tab.value))

function count(s: Forecast['status']) {
  return list.value.filter((f) => f.status === s).length
}

function statusLabel(s: Forecast['status']) {
  return ({ predicted: '待采购', normal: '正常', insufficient: '样本不足', idle: '无消耗' } as Record<string, string>)[s] || s
}

function statusClass(s: Forecast['status']) {
  return s === 'predicted' ? 'pill-danger' : s === 'normal' ? 'pill-ok' : s === 'insufficient' ? 'pill-muted' : 'pill-info'
}

async function load() {
  try {
    list.value = await consumptionApi.board()
    if (visible.value.length === 0) {
      const first = list.value.find((f) => f.status === 'predicted') || list.value[0]
      if (first) tab.value = first.status
    }
  } catch (e) {
    showToast((e as Error).message)
  }
}

async function recalc() {
  recalcing.value = true
  try {
    const res = await consumptionApi.recalc('manual')
    showToast(`重算 ${res.updated} 件，命中待采购 ${res.predicted} 件`)
    await load()
  } catch (e) {
    showToast((e as Error).message)
  } finally {
    recalcing.value = false
  }
}

async function onHandle(f: Forecast, action: 'purchased' | 'ignored' | 'deferred') {
  try {
    await consumptionApi.handle(f.itemId, action)
    showToast(action === 'purchased' ? '已标记采购，画像已重置' : '已处理')
    await load()
  } catch (e) {
    showToast((e as Error).message)
  }
}

function openAlert(f: Forecast) {
  alertItem.value = f
  alertDays.value = f.alertDays ?? 7
  alertOpen.value = true
}

async function saveAlert() {
  if (!alertItem.value) return
  savingAlert.value = true
  try {
    await consumptionApi.setAlertDays(alertItem.value.itemId, alertDays.value)
    alertOpen.value = false
    showToast('已保存')
    await load()
  } catch (e) {
    showToast((e as Error).message)
  } finally {
    savingAlert.value = false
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
.forecast-metrics {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px;
  background: #f6faf8;
  border: 1px solid #e3efe9;
  border-radius: 12px;
  padding: 10px 12px;
  font-size: 13px;
}
@media (max-width: 560px) {
  .forecast-metrics {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
