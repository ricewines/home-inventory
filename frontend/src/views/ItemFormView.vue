<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2 class="page-title">{{ isEdit ? '编辑物品' : '新增物品' }}</h2>
        <div class="page-sub">带 <span style="color: var(--danger)">*</span> 为必填；位置支持选择已有或现场新建</div>
      </div>
      <van-button size="small" plain @click="$router.back()">返回</van-button>
    </div>

    <div class="card">
      <div class="form-grid">
        <div class="full">
          <label class="field-label">物品名称 <span style="color: var(--danger)">*</span></label>
          <van-field v-model="form.name" placeholder="如：抽纸、牛奶、iPhone 15" name="form-name" id="form-name" autocomplete="off" />
        </div>

        <div>
          <label class="field-label">分类 <span style="color: var(--danger)">*</span></label>
          <select v-model="form.categoryId" class="select" name="form-category-id" id="form-category-id" autocomplete="off">
            <option value="">请选择分类</option>
            <option v-for="c in categories" :key="c.id" :value="String(c.id)">{{ c.name }}</option>
          </select>
        </div>

        <div>
          <label class="field-label">五级位置 <span style="color: var(--danger)">*</span></label>
          <div class="row" style="gap: 8px">
            <van-field
              v-model="form.locationCode"
              placeholder="点击右侧选择，或粘贴编码"
              style="flex: 1" name="form-location-code" id="form-location-code" autocomplete="off" />
            <van-button size="small" type="primary" plain @click="openLocationPicker">选择</van-button>
          </div>
          <div v-if="locationPathText" class="muted" style="margin-top: 4px">{{ locationPathText }}</div>
        </div>

        <div>
          <label class="field-label">数量 <span style="color: var(--danger)">*</span></label>
          <van-stepper v-model="numQty" :min="0" :step="1" :decimal-length="1" />
        </div>

        <div>
          <label class="field-label">单位 <span style="color: var(--danger)">*</span>（默认可选，支持自定义）</label>
          <!-- 单位：默认下拉可选，选中后仍可再次点下拉重选；选“自定义…”后显示输入框 -->
          <select v-model="unitSelect" class="select" name="unit-select" id="unit-select" autocomplete="off">
            <option value="">请选择单位</option>
            <option v-for="u in unitOptions" :key="u" :value="u">{{ u }}</option>
            <option value="__custom__">自定义…</option>
          </select>
          <input
            v-if="unitSelect === '__custom__'"
            v-model="unitCustom"
            class="select"
            style="margin-top: 6px"
            placeholder="输入自定义单位，如：提 / 盒 / 瓶 / 台" name="unit-custom" id="unit-custom" autocomplete="off" />
        </div>

        <div>
          <label class="field-label">品牌</label>
          <van-field v-model="form.brand" placeholder="选填" name="form-brand" id="form-brand" autocomplete="off" />
        </div>
        <div>
          <label class="field-label">型号</label>
          <van-field v-model="form.model" placeholder="选填" name="form-model" id="form-model" autocomplete="off" />
        </div>

        <div>
          <label class="field-label">单价（元）</label>
          <van-field v-model="form.price" type="number" placeholder="可点下方计算器算" name="form-price" id="form-price" autocomplete="off" />
          <div class="calc-panel" style="margin-top: 8px">
            <div class="row" style="gap: 6px; align-items: center; flex-wrap: wrap">
              <span class="muted">总价</span>
              <input v-model="priceCalc.total" class="mini-input" type="number" placeholder="¥" name="price-calc-total" id="price-calc-total" autocomplete="off" />
              <span class="muted">÷ 数量</span>
              <input v-model="priceCalc.count" class="mini-input" type="number" placeholder="件" name="price-calc-count" id="price-calc-count" autocomplete="off" />
              <van-button size="mini" type="primary" plain @click="applyPriceCalc">算单价</van-button>
            </div>
            <div v-if="priceCalc.result !== null" class="muted">
              折算单价 <b class="mono">¥{{ priceCalc.result.toFixed(2) }}</b> / 单位
            </div>
          </div>
        </div>

        <div>
          <label class="field-label">安全库存（低于则进补货清单）</label>
          <van-field v-model="form.lowStock" type="number" placeholder="如：3" name="form-low-stock" id="form-low-stock" autocomplete="off" />
        </div>
        <div>
          <label class="field-label">目标库存（默认安全库存×2）</label>
          <van-field v-model="form.targetStock" type="number" placeholder="如：12" name="form-target-stock" id="form-target-stock" autocomplete="off" />
        </div>

        <div>
          <label class="field-label">购买日期</label>
          <van-field v-model="form.purchaseDate" type="date" placeholder="yyyy-mm-dd" name="form-purchase-date" id="form-purchase-date" autocomplete="off" />
        </div>
        <div>
          <label class="field-label">到期日（驱动临期预警）</label>
          <van-field v-model="form.expiryDate" type="date" placeholder="yyyy-mm-dd" name="form-expiry-date" id="form-expiry-date" autocomplete="off" />
        </div>
        <div>
          <label class="field-label">保修到期日</label>
          <van-field v-model="form.warrantyDate" type="date" placeholder="yyyy-mm-dd" name="form-warranty-date" id="form-warranty-date" autocomplete="off" />
        </div>
        <div>
          <label class="field-label">折旧年限（空则取分类默认）</label>
          <van-field v-model="form.useYears" type="number" placeholder="如：3" name="form-use-years" id="form-use-years" autocomplete="off" />
        </div>

        <div>
          <label class="field-label">条码</label>
          <van-field v-model="form.barcode" placeholder="选填" name="form-barcode" id="form-barcode" autocomplete="off" />
        </div>
        <div class="full">
          <label class="field-label">备注</label>
          <van-field v-model="form.note" type="textarea" rows="2" autosize placeholder="选填" name="form-note" id="form-note" autocomplete="off" />
        </div>

        <div class="full">
          <div class="calc-panel">
            <div class="row-between">
              <b style="font-size: 13px">消耗速率参考计算器</b>
              <span class="muted">用于判断补货提前量，不写入物品</span>
            </div>
            <div class="row" style="gap: 6px; align-items: center; flex-wrap: wrap">
              <input v-model="rateCalc.qty" class="mini-input" type="number" placeholder="消耗量" name="rate-calc-qty" id="rate-calc-qty" autocomplete="off" />
              <span class="muted">单位，用了</span>
              <input v-model="rateCalc.days" class="mini-input" type="number" placeholder="天数" name="rate-calc-days" id="rate-calc-days" autocomplete="off" />
              <span class="muted">天</span>
              <van-button size="mini" type="primary" plain @click="calcRate">算速率</van-button>
            </div>
            <div v-if="rateCalc.result !== null" class="muted">
              日均消耗 <b class="mono">{{ rateCalc.result.toFixed(3) }}</b> /天，
              当前库存约可再用
              <b class="mono">{{ rateDaysLeft }}</b> 天
            </div>
          </div>
        </div>
      </div>

      <div class="row" style="margin-top: 18px; justify-content: flex-end; gap: 10px">
        <van-button round plain @click="$router.back()">取消</van-button>
        <van-button round type="primary" :loading="saving" @click="submit">{{ isEdit ? '保存修改' : '确认新增' }}</van-button>
      </div>
    </div>

    <!-- 位置选择弹窗 -->
    <van-popup v-model:show="locOpen" position="bottom" round :style="{ maxHeight: '80vh' }">
      <div style="padding: 18px 18px 24px">
        <div class="row-between" style="margin-bottom: 10px">
          <b>选择五级位置</b>
          <button class="icon-btn" type="button" @click="locOpen = false"><van-icon name="cross" /></button>
        </div>
        <div class="muted" style="margin-bottom: 10px">编码规则：房屋H . 房间R . 区域Z . 容器C . 格位S</div>

        <div class="loc-picker">
          <div
            v-for="n in flatLocations"
            :key="n.code"
            class="loc-node"
            :class="{ active: form.locationCode === n.code }"
            :style="{ paddingLeft: 10 + (n.depth || 0) * 18 + 'px' }"
            @click="pickLocation(n.code)"
          >
            <span>
              <van-icon :name="n.hasChildren ? 'down' : 'location-o'" size="13" style="margin-right: 4px" />
              {{ n.name }}
            </span>
            <span class="code-chip">{{ n.code }}</span>
          </div>
        </div>

        <div class="calc-panel" style="margin-top: 12px">
          <div class="row-between">
            <b style="font-size: 13px">现场新建子位置</b>
            <span class="muted">父位置：{{ selectedLocationName || '请先选一个位置' }}</span>
          </div>
          <div class="row" style="gap: 8px">
            <van-field v-model="newLocName" placeholder="如：吊柜" style="flex: 1" name="new-loc-name" id="new-loc-name" autocomplete="off" />
            <van-button size="small" type="primary" :disabled="!newLocName.trim()" :loading="creatingLoc" @click="addChildLocation">
              添加
            </van-button>
          </div>
        </div>
      </div>
    </van-popup>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showToast } from 'vant'
import { itemApi, locationApi, systemApi } from '@/api'
import type { Category, ItemCreatePayload, LocationNode } from '@/types'
import { calcDailyRate, calcUnitPrice, daysLeftFromRate, toNumberOrNull as numOrNull } from '@/utils/calc'

const route = useRoute()
const router = useRouter()

const isEdit = computed(() => !!route.params.id)
const itemId = computed(() => Number(route.params.id))

const categories = ref<Category[]>([])
const locations = ref<LocationNode[]>([])
// 单位可选项：默认候选，载入配置后合并自定义单位
const unitOptions = ref<string[]>(['提', '盒', '瓶', '台', '件', '袋', '个', '本', '支', '卷', '箱', '桶', '包', '千克', '克', '升', '毫升', '米'])
// 单位选择状态：unitSelect 为下拉选中值（预设单位或 __custom__），unitCustom 为自定义输入值
const unitSelect = ref('')
const unitCustom = ref('')
// 最终单位值：选“自定义…”时取输入内容，否则取下拉选中值
const unitValue = computed(() => (unitSelect.value === '__custom__' ? unitCustom.value.trim() : unitSelect.value))
// 编辑回填：单位在候选内则直接选中，否则进入自定义模式并填入输入框
function setUnit(u: string) {
  if (u && unitOptions.value.includes(u)) {
    unitSelect.value = u
    unitCustom.value = ''
  } else if (u) {
    unitSelect.value = '__custom__'
    unitCustom.value = u
  } else {
    unitSelect.value = ''
    unitCustom.value = ''
  }
}
const locOpen = ref(false)
const newLocName = ref('')
const creatingLoc = ref(false)
const saving = ref(false)

const form = reactive({
  name: '', categoryId: '', brand: '', model: '',
  locationCode: '', price: '', lowStock: '', targetStock: '',
  purchaseDate: '', expiryDate: '', warrantyDate: '', useYears: '',
  barcode: '', note: ''
})
const numQty = ref(1)

const priceCalc = reactive<{ total: string; count: string; result: number | null }>({ total: '', count: '', result: null })
const rateCalc = reactive<{ qty: string; days: string; result: number | null }>({ qty: '', days: '', result: null })

interface FlatLoc extends LocationNode { depth: number; hasChildren: boolean }
const flatLocations = computed<FlatLoc[]>(() => {
  const out: FlatLoc[] = []
  const walk = (nodes: LocationNode[], depth: number) => {
    for (const n of nodes) {
      out.push({ ...n, depth, hasChildren: !!(n.children && n.children.length) })
      if (n.children?.length) walk(n.children, depth + 1)
    }
  }
  walk(locations.value, 0)
  return out
})

const selectedLocationName = computed(() => flatLocations.value.find((n) => n.code === form.locationCode)?.name || '')
const locationPathText = computed(() => {
  if (!form.locationCode) return ''
  const chain: string[] = []
  let cur = flatLocations.value.find((n) => n.code === form.locationCode)
  while (cur) {
    chain.unshift(cur.name)
    const parentCode = cur.code.includes('.') ? cur.code.slice(0, cur.code.lastIndexOf('.')) : ''
    cur = flatLocations.value.find((n) => n.code === parentCode)
  }
  return chain.join(' / ')
})

const rateDaysLeft = computed(() => daysLeftFromRate(numQty.value, rateCalc.result))

function openLocationPicker() {
  locOpen.value = true
}

function pickLocation(code: string) {
  form.locationCode = code
  locOpen.value = false
}

async function addChildLocation() {
  if (!form.locationCode) {
    showToast('请先选中一个父位置')
    return
  }
  if (!newLocName.value.trim()) return
  creatingLoc.value = true
  try {
    const created = await locationApi.create(form.locationCode, newLocName.value.trim())
    newLocName.value = ''
    locations.value = await locationApi.tree()
    form.locationCode = created.code
    showToast(`已创建 ${created.code}`)
  } catch (e) {
    showToast((e as Error).message)
  } finally {
    creatingLoc.value = false
  }
}

function applyPriceCalc() {
  const unit = calcUnitPrice(priceCalc.total, priceCalc.count)
  if (unit === null) {
    showToast('请输入总价和数量')
    return
  }
  priceCalc.result = unit
  form.price = unit.toFixed(2)
}

function calcRate() {
  const rate = calcDailyRate(rateCalc.qty, rateCalc.days)
  if (rate === null) {
    showToast('请输入消耗量和天数')
    return
  }
  rateCalc.result = rate
}

function validate(): string | null {
  if (!form.name.trim()) return '请填写物品名称'
  if (!form.categoryId) return '请选择分类'
  if (!unitValue.value) return '请选择或填写单位'
  if (!form.locationCode.trim()) return '请选择或填写位置编码'
  if (numQty.value < 0) return '数量不能为负'
  if (form.purchaseDate && form.expiryDate && form.expiryDate < form.purchaseDate) return '到期日不能早于购买日期'
  return null
}

async function submit() {
  const err = validate()
  if (err) {
    showToast(err)
    return
  }
  const payload: ItemCreatePayload = {
    name: form.name.trim(),
    categoryId: Number(form.categoryId),
    brand: form.brand.trim() || undefined,
    model: form.model.trim() || undefined,
    qty: Number(numQty.value) || 0,
    unit: unitValue.value,
    locationCode: form.locationCode.trim(),
    price: numOrNull(form.price),
    purchaseDate: form.purchaseDate || undefined,
    expiryDate: form.expiryDate || undefined,
    warrantyDate: form.warrantyDate || undefined,
    useYears: numOrNull(form.useYears),
    lowStock: numOrNull(form.lowStock),
    targetStock: numOrNull(form.targetStock),
    barcode: form.barcode.trim() || undefined,
    note: form.note.trim() || undefined
  }
  saving.value = true
  try {
    if (isEdit.value) {
      await itemApi.update(itemId.value, payload)
      showToast('已保存修改')
    } else {
      await itemApi.create(payload)
      showToast('物品已登记')
    }
    router.replace('/items')
  } catch (e) {
    showToast((e as Error).message)
  } finally {
    saving.value = false
  }
}

onMounted(async () => {
  try {
    // 并行载入分类、位置树与配置（配置中含单位可选项）
    const [cats, tree, cfg] = await Promise.all([
      systemApi.categories(), locationApi.tree(), systemApi.config()
    ])
    categories.value = cats
    locations.value = tree
    // 合并配置中的单位选项（去重并保持顺序），供 datalist 选择
    const raw = cfg['unit_options']
    if (raw) {
      const custom = raw.split(',').map((s) => s.trim()).filter(Boolean)
      unitOptions.value = Array.from(new Set([...unitOptions.value, ...custom]))
    }
  } catch (e) {
    showToast((e as Error).message)
  }
  if (isEdit.value) {
    try {
      const it = await itemApi.detail(itemId.value)
      form.name = it.name
      form.categoryId = String(it.categoryId ?? '')
      form.brand = it.brand || ''
      form.model = it.model || ''
      setUnit(it.unit || '')
      form.locationCode = it.locationCode || ''
      form.price = it.price != null ? String(it.price) : ''
      form.lowStock = it.lowStock != null ? String(it.lowStock) : ''
      form.targetStock = it.targetStock != null ? String(it.targetStock) : ''
      form.purchaseDate = it.purchaseDate || ''
      form.expiryDate = it.expiryDate || ''
      form.warrantyDate = it.warrantyDate || ''
      form.useYears = it.useYears != null ? String(it.useYears) : ''
      form.barcode = it.barcode || ''
      form.note = it.note || ''
      numQty.value = Number(it.qty) || 0
    } catch (e) {
      showToast((e as Error).message)
    }
  }
})
</script>

<style scoped>
.select {
  width: 100%;
  height: 40px;
  border: 1px solid var(--line);
  border-radius: 10px;
  padding: 0 10px;
  font-size: 14px;
  color: var(--text);
  background: #fff;
  outline: none;
}

.loc-picker {
  max-height: 300px;
  overflow-y: auto;
  border: 1px solid var(--line);
  border-radius: 12px;
  padding: 6px;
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
