<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h2 class="page-title">五级位置</h2>
        <div class="page-sub">房屋(H) → 房间(R) → 区域(Z) → 容器(C) → 格位(S)，拿着平板按位置盘点</div>
      </div>
      <van-button size="small" type="primary" plain icon="plus" @click="addRootHint">新增位置</van-button>
    </div>

    <div class="loc-layout">
      <!-- 左侧位置树 + 按物品找位置 -->
      <div class="card loc-tree-card">
        <!-- 按物品找位置：输入物品名/品牌/条码，查出它所在的五级中文位置，点击直接定位 -->
        <div class="find-box">
          <div class="field-label" style="margin-bottom: 4px">按物品找位置</div>
          <van-field
            v-model="itemFindKeyword"
            placeholder="输入物品名 / 品牌 / 条码"
            left-icon="search"
            clearable
            style="background: #f4f8f6; border-radius: 10px; padding: 6px 10px"
            @keyup.enter="searchItemsForLocation"
            @clear="clearItemFind" name="item-find-keyword" id="item-find-keyword" autocomplete="off">
            <template #button>
              <van-button size="mini" type="primary" :loading="itemFindLoading" @click="searchItemsForLocation">查询</van-button>
            </template>
          </van-field>
          <div v-if="itemFindSearched && itemFindResults.length === 0" class="muted" style="padding: 8px 2px">
            没有找到匹配的物品
          </div>
          <div v-if="itemFindResults.length" class="find-results">
            <button
              v-for="it in itemFindResults"
              :key="it.id"
              type="button"
              class="find-result"
              :class="{ active: highlightItemId === it.id }"
              :title="`点击定位「${it.name}」所在位置`"
              @click="focusItemLocation(it)"
            >
              <span class="find-name">{{ it.name }} <span class="muted">· {{ it.qty }}{{ it.unit }}</span></span>
              <span class="find-path">
                <van-icon name="location-o" size="12" />
                {{ locationPathOf(it.locationCode, pathMap) }}
              </span>
              <span class="code-chip">{{ it.locationCode }}</span>
            </button>
          </div>
        </div>

        <div class="field-label" style="margin: 12px 0 4px">按位置找物品</div>
        <van-field
          v-model="treeKeyword"
          placeholder="搜索位置名 / 编码"
          left-icon="search"
          clearable
          style="margin-bottom: 8px; background: #f4f8f6; border-radius: 10px; padding: 6px 10px" name="tree-keyword" id="tree-keyword" autocomplete="off" />
        <div v-if="filteredTree.length === 0" class="empty">没有匹配的位置</div>
        <template v-for="n in filteredTree" :key="n.code">
          <div
            :id="'loc-node-' + n.code"
            class="loc-node"
            :class="{ active: selectedCode === n.code }"
            :style="{ paddingLeft: 10 + n.depth * 14 + 'px' }"
            @click="selectNode(n.code)"
          >
            <span style="display: inline-flex; align-items: center; gap: 4px; min-width: 0">
              <van-icon :name="n.hasChildren ? (expanded.has(n.code) ? 'arrow-down' : 'arrow') : 'location-o'" size="13"
                        @click.stop="toggleExpand(n.code)" />
              <span style="overflow: hidden; text-overflow: ellipsis; white-space: nowrap">{{ n.name }}</span>
            </span>
            <span class="pill pill-muted" style="padding: 0 7px">{{ countOf(n.code) }}</span>
          </div>
        </template>
      </div>

      <!-- 右侧：选中位置的物品 + 操作 -->
      <div>
        <div class="card" style="margin-bottom: 14px">
          <div class="row-between wrap" style="gap: 10px">
            <div>
              <b style="font-size: 15px">{{ selectedNode?.name || '全部物品' }}</b>
              <span v-if="selectedCode" class="code-chip" style="margin-left: 6px">{{ selectedCode }}</span>
              <div v-if="selectedPath" class="muted loc-breadcrumb" style="margin-top: 3px">{{ selectedPath }}</div>
              <div class="muted" style="margin-top: 3px">共 {{ currentItems.length }} 件物品</div>
            </div>
            <div class="row wrap" style="gap: 8px">
              <van-button size="small" type="primary" plain icon="plus" :disabled="!selectedCode" @click="openAddChild">
                在此新增子位置
              </van-button>
              <van-button size="small" plain :disabled="!selectedCode" @click="goNextLocation">下一位置</van-button>
              <van-button size="small" type="primary" icon="plus" @click="openQuickAdd">登记物品</van-button>
            </div>
          </div>

          <div v-if="addingChild" class="calc-panel" style="margin-top: 12px">
            <div class="muted">在「{{ selectedNode?.name }}」下新增（自动分配下一级编码）：</div>
            <div class="row" style="gap: 8px">
              <van-field v-model="childName" placeholder="子位置名称，如：吊柜" style="flex: 1" name="child-name" id="child-name" autocomplete="off" />
              <van-button size="small" type="primary" :loading="savingChild" @click="confirmAddChild">添加</van-button>
              <van-button size="small" plain @click="addingChild = false">取消</van-button>
            </div>
          </div>
        </div>

        <!-- 快速登记面板：位置固定在左侧当前选中项，登记后清空表单但位置不动，可连续添加 -->
        <div v-if="quickAddOpen" class="card" style="margin-bottom: 14px">
          <div class="row-between" style="margin-bottom: 10px">
            <b style="font-size: 14px">在当前位置登记物品</b>
            <button class="icon-btn" type="button" @click="quickAddOpen = false"><van-icon name="cross" /></button>
          </div>
          <div class="muted" style="margin-bottom: 10px">
            登记位置：<span class="code-chip">{{ quickLocationCode || '未选择' }}</span>
            <span v-if="quickLocationName"> · {{ quickLocationName }}</span>
            <span v-if="!quickLocationCode">（请先在左侧点选位置）</span>
          </div>
          <div class="form-grid">
            <div>
              <label class="field-label">物品名称 <span style="color: var(--danger)">*</span></label>
              <van-field v-model="quick.name" placeholder="如：抽纸、牛奶、iPhone 15" name="quick-name" id="quick-name" autocomplete="off" />
            </div>
            <div>
              <label class="field-label">分类 <span style="color: var(--danger)">*</span></label>
              <select v-model="quick.categoryId" class="select" name="quick-category-id" id="quick-category-id" autocomplete="off">
                <option value="">请选择分类</option>
                <option v-for="c in categories" :key="c.id" :value="String(c.id)">{{ c.name }}</option>
              </select>
            </div>
            <div>
              <label class="field-label">五级位置 <span style="color: var(--danger)">*</span></label>
              <div class="row" style="gap: 8px">
                <van-field :model-value="quickLocationCode" readonly placeholder="在左侧点选位置" style="flex: 1" name="quick-location-code" id="quick-location-code" autocomplete="off" />
                <van-button size="small" type="primary" plain @click="goNextLocation">下一位置</van-button>
              </div>
              <div v-if="quickLocationName" class="muted" style="margin-top: 4px">{{ quickLocationName }}</div>
            </div>
            <div>
              <label class="field-label">数量 <span style="color: var(--danger)">*</span></label>
              <van-stepper v-model="quick.qty" :min="0" :step="1" :decimal-length="1" />
            </div>
            <div>
              <label class="field-label">单位 <span style="color: var(--danger)">*</span>（默认可选，支持自定义）</label>
              <!-- 单位：默认下拉可选，选中后仍可再次点下拉重选；选“自定义…”后显示输入框 -->
              <select v-model="quickUnitSelect" class="select" name="quick-unit-select" id="quick-unit-select" autocomplete="off">
                <option value="">请选择单位</option>
                <option v-for="u in unitOptions" :key="u" :value="u">{{ u }}</option>
                <option value="__custom__">自定义…</option>
              </select>
              <input
                v-if="quickUnitSelect === '__custom__'"
                v-model="quickUnitCustom"
                class="select"
                style="margin-top: 6px"
                placeholder="输入自定义单位，如：提 / 盒 / 瓶 / 台" name="quick-unit-custom" id="quick-unit-custom" autocomplete="off" />
            </div>
            <div>
              <label class="field-label">品牌</label>
              <van-field v-model="quick.brand" placeholder="选填" name="quick-brand" id="quick-brand" autocomplete="off" />
            </div>
            <div>
              <label class="field-label">型号</label>
              <van-field v-model="quick.model" placeholder="选填" name="quick-model" id="quick-model" autocomplete="off" />
            </div>
            <div>
              <label class="field-label">单价（元）</label>
              <van-field v-model="quick.price" type="number" placeholder="选填" name="quick-price" id="quick-price" autocomplete="off" />
            </div>
            <div>
              <label class="field-label">安全库存（低于则进补货清单）</label>
              <van-field v-model="quick.lowStock" type="number" placeholder="如：3" name="quick-low-stock" id="quick-low-stock" autocomplete="off" />
            </div>
            <div>
              <label class="field-label">目标库存（默认安全库存×2）</label>
              <van-field v-model="quick.targetStock" type="number" placeholder="如：12" name="quick-target-stock" id="quick-target-stock" autocomplete="off" />
            </div>
            <div>
              <label class="field-label">购买日期</label>
              <van-field v-model="quick.purchaseDate" type="date" placeholder="yyyy-mm-dd" name="quick-purchase-date" id="quick-purchase-date" autocomplete="off" />
            </div>
            <div>
              <label class="field-label">到期日（驱动临期预警）</label>
              <van-field v-model="quick.expiryDate" type="date" placeholder="yyyy-mm-dd" name="quick-expiry-date" id="quick-expiry-date" autocomplete="off" />
            </div>
            <div>
              <label class="field-label">保修到期日</label>
              <van-field v-model="quick.warrantyDate" type="date" placeholder="yyyy-mm-dd" name="quick-warranty-date" id="quick-warranty-date" autocomplete="off" />
            </div>
            <div>
              <label class="field-label">折旧年限（空则取分类默认）</label>
              <van-field v-model="quick.useYears" type="number" placeholder="如：3" name="quick-use-years" id="quick-use-years" autocomplete="off" />
            </div>
            <div>
              <label class="field-label">条码</label>
              <van-field v-model="quick.barcode" placeholder="选填" name="quick-barcode" id="quick-barcode" autocomplete="off" />
            </div>
            <div class="full">
              <label class="field-label">备注</label>
              <van-field v-model="quick.note" type="textarea" rows="2" autosize placeholder="选填" name="quick-note" id="quick-note" autocomplete="off" />
            </div>
          </div>
          <div class="row" style="margin-top: 12px; justify-content: flex-end; gap: 8px">
            <van-button size="small" plain @click="goNextLocation">下一位置</van-button>
            <van-button size="small" type="primary" :loading="savingQuick" @click="submitQuick">保存并继续</van-button>
          </div>
        </div>

        <div v-if="currentItems.length === 0" class="empty">
          该位置下暂时没有物品。
        </div>
        <div v-else :class="app.device === 'mobile' ? 'loc-items-mobile' : 'loc-items'">
          <div
            v-for="it in currentItems"
            :key="it.id"
            :id="'loc-item-' + it.id"
            class="item-card"
            :class="{ 'item-card-focus': highlightItemId === it.id }"
          >
            <div class="row-between" style="align-items: flex-start">
              <div style="min-width: 0">
                <div class="item-name">{{ it.name }}</div>
                <div class="item-meta">
                  <span class="code-chip">{{ it.locationCode }}</span>
                  <span v-if="it.expiryDate">到期 {{ it.expiryDate }}</span>
                </div>
              </div>
              <div class="mono" style="font-size: 18px; font-weight: 700; flex: none">
                {{ it.qty }}<span style="font-size: 12px">{{ it.unit }}</span>
              </div>
            </div>
            <div class="row wrap" style="gap: 8px">
              <van-button size="small" type="primary" plain @click="openCount(it)">盘点</van-button>
              <van-button size="small" plain @click="$router.push(`/items/${it.id}/edit`)">编辑</van-button>
              <van-button size="small" plain type="danger" style="margin-left: auto" @click="removeItem(it)">删除</van-button>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 盘点弹窗 -->
    <van-popup v-model:show="countOpen" position="bottom" round>
      <div style="padding: 18px 18px 26px">
        <div class="row-between" style="margin-bottom: 12px">
          <b>盘点 · {{ countItem?.name }}</b>
          <button class="icon-btn" type="button" @click="countOpen = false"><van-icon name="cross" /></button>
        </div>
        <div class="muted" style="margin-bottom: 10px">系统库存 {{ countItem?.qty }} {{ countItem?.unit }}，请录入实际剩余数量：</div>
        <van-stepper v-model="countValue" :min="0" :step="1" :decimal-length="1" />
        <div class="muted" style="margin-top: 8px">
          差额：{{ diffText }}
        </div>
        <van-button block round type="primary" style="margin-top: 14px" :loading="savingCount" @click="submitCount">
          确认盘点
        </van-button>
      </div>
    </van-popup>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { showConfirmDialog, showToast } from 'vant'
import { itemApi, locationApi, systemApi } from '@/api'
import { useAppStore } from '@/stores/app'
import { ancestorCodes, buildLocationPathMap, locationPathOf, resolveExistingCode } from '@/utils/location'
import type { Category, Item, LocationNode } from '@/types'

const app = useAppStore()
const route = useRoute()

const tree = ref<LocationNode[]>([])
const allItems = ref<Item[]>([])
const treeKeyword = ref('')
const selectedCode = ref('')
const expanded = ref<Set<string>>(new Set())

// 位置编码 → 中文全路径映射（如 H01.R05 → 我家 / 主卧）
const pathMap = computed(() => buildLocationPathMap(tree.value))
// 当前选中位置的完整中文路径（右侧标题下方展示）
const selectedPath = computed(() => locationPathOf(selectedCode.value, pathMap.value))

// 按物品找位置：关键词、查询结果、加载与是否已查询标记
const itemFindKeyword = ref('')
const itemFindResults = ref<Item[]>([])
const itemFindLoading = ref(false)
const itemFindSearched = ref(false)
// 当前高亮的物品 id：从物品台账跳转或点击查询结果时高亮并滚动到卡片
const highlightItemId = ref<number | null>(null)

const addingChild = ref(false)
const childName = ref('')
const savingChild = ref(false)

const countOpen = ref(false)
const countItem = ref<Item | null>(null)
const countValue = ref(0)
const savingCount = ref(false)

// 快速登记：分类与单位候选项
const categories = ref<Category[]>([])
const unitOptions = ref<string[]>(['提', '盒', '瓶', '台', '件', '袋', '个', '本', '支', '卷', '箱', '桶', '包', '千克', '克', '升', '毫升', '米'])
const quickAddOpen = ref(false)
const savingQuick = ref(false)
// 快速登记表单：字段与新增物品页（ItemFormView）保持一致
const quick = ref({
  name: '', categoryId: '', qty: 1, brand: '', model: '', price: '',
  lowStock: '', targetStock: '', purchaseDate: '', expiryDate: '', warrantyDate: '',
  useYears: '', barcode: '', note: ''
})
// 快速登记单位选择状态：下拉选中值 + 自定义输入值
const quickUnitSelect = ref('')
const quickUnitCustom = ref('')
// 最终单位值：选“自定义…”时取输入内容，否则取下拉选中值
const quickUnitValue = computed(() =>
  quickUnitSelect.value === '__custom__' ? quickUnitCustom.value.trim() : quickUnitSelect.value)
// 登记位置快照：打开面板时锁定位置，保存后位置不动；点下一位置/左侧位置才更新
const quickLocationCode = ref('')

// 登记位置名称（由编码在树中定位）
const quickLocationName = computed(() => flat.value.find((n) => n.code === quickLocationCode.value)?.name || '')

interface FlatNode extends LocationNode {
  depth: number
  hasChildren: boolean
}

const flat = computed<FlatNode[]>(() => {
  const out: FlatNode[] = []
  const walk = (nodes: LocationNode[], depth: number) => {
    for (const n of nodes) {
      out.push({ ...n, depth, hasChildren: !!(n.children && n.children.length) })
      if (n.children?.length && expanded.value.has(n.code)) walk(n.children, depth + 1)
    }
  }
  walk(tree.value, 0)
  return out
})

const filteredTree = computed(() => {
  const kw = treeKeyword.value.trim().toLowerCase()
  if (!kw) return flat.value
  return flat.value.filter((n) => n.code.toLowerCase().includes(kw) || n.name.toLowerCase().includes(kw))
})

const selectedNode = computed(() => flat.value.find((n) => n.code === selectedCode.value))

const currentItems = computed(() => {
  if (!selectedCode.value) return allItems.value
  const prefix = selectedCode.value + '.'
  return allItems.value.filter((it) => it.locationCode === selectedCode.value || it.locationCode.startsWith(prefix))
})

const diffText = computed(() => {
  if (!countItem.value) return ''
  const diff = Number(countValue.value) - Number(countItem.value.qty)
  if (diff === 0) return '与系统库存一致'
  return diff > 0 ? `盘盈 ${diff} ${countItem.value.unit}，将补记入库` : `盘亏 ${Math.abs(diff)} ${countItem.value.unit}，将补记出库`
})

function countOf(code: string) {
  const prefix = code + '.'
  return allItems.value.filter((it) => it.locationCode === code || it.locationCode.startsWith(prefix)).length
}

function toggleExpand(code: string) {
  const s = new Set(expanded.value)
  if (s.has(code)) s.delete(code)
  else s.add(code)
  expanded.value = s
}

async function selectNode(code: string) {
  selectedCode.value = code
  // 手动切换位置时清除物品高亮
  highlightItemId.value = null
  // 左侧点选位置时，若快速登记面板打开则同步登记位置，方便切换后直接登记
  if (quickAddOpen.value) quickLocationCode.value = code
}

/** 树中已存在的编码集合（用于把物品编码收敛到最近存在的节点）。 */
function existingCodes(): string[] {
  return flat.value.map((n) => n.code)
}

/** 把物品加入当前列表（若不在前 200 条里）并滚动/高亮其卡片。 */
function revealItem(it: Item) {
  // 1. 若现有列表中还没有该物品（超出分页上限），先补进列表
  if (!allItems.value.some((x) => x.id === it.id)) allItems.value = [it, ...allItems.value]
  // 2. 计算该物品最近的可用位置编码
  const target = resolveExistingCode(it.locationCode, existingCodes()) || it.locationCode
  // 3. 选中位置并展开所有祖先节点，保证树中可见
  selectedCode.value = target
  expanded.value = new Set([...expanded.value, ...ancestorCodes(target), target])
  // 4. 高亮物品卡片
  highlightItemId.value = it.id
  // 5. 等 DOM 更新后滚动到物品卡片与对应位置节点
  nextTick(() => {
    document.getElementById(`loc-item-${it.id}`)?.scrollIntoView({ block: 'center', behavior: 'smooth' })
    document.getElementById(`loc-node-${target}`)?.scrollIntoView({ block: 'nearest' })
  })
}

/** 按物品找位置：调用后端关键词检索（名称/品牌/型号/条码），返回匹配物品。 */
async function searchItemsForLocation() {
  const kw = itemFindKeyword.value.trim()
  // 1. 空关键词：清空结果
  if (!kw) {
    clearItemFind()
    return
  }
  // 2. 发起查询
  itemFindLoading.value = true
  try {
    const res = await itemApi.list({ keyword: kw, page: 1, size: 20 })
    itemFindResults.value = res.items
    itemFindSearched.value = true
  } catch (e) {
    showToast((e as Error).message)
  } finally {
    itemFindLoading.value = false
  }
}

/** 清空按物品找位置的查询状态。 */
function clearItemFind() {
  itemFindResults.value = []
  itemFindSearched.value = false
}

/** 点击查询结果：定位到物品所在位置并高亮物品卡片。 */
function focusItemLocation(it: Item) {
  revealItem(it)
  showToast(`已定位到 ${locationPathOf(it.locationCode, pathMap.value)}`)
}

/** 处理路由 query：?code=位置编码&item=物品id（从物品台账点击位置跳转而来）。 */
async function applyRouteQuery() {
  const code = typeof route.query.code === 'string' ? route.query.code : ''
  if (!code) return
  // 1. 编码收敛到树中最近存在的节点
  const target = resolveExistingCode(code, existingCodes())
  if (!target) {
    showToast(`未找到位置 ${code}`)
    return
  }
  // 2. 选中并展开祖先节点
  selectedCode.value = target
  expanded.value = new Set([...expanded.value, ...ancestorCodes(target), target])
  // 3. 若带物品 id：补齐列表、高亮该物品并滚动到卡片
  const itemId = Number(route.query.item || 0)
  if (itemId) {
    // 物品可能不在前 200 条列表里，按 id 拉取详情补进列表
    if (!allItems.value.some((x) => x.id === itemId)) {
      try {
        const detail = await itemApi.detail(itemId)
        allItems.value = [detail, ...allItems.value]
      } catch {
        // 详情拉取失败不影响位置定位本身
      }
    }
    highlightItemId.value = itemId
    await nextTick()
    document.getElementById(`loc-item-${itemId}`)?.scrollIntoView({ block: 'center', behavior: 'smooth' })
  }
}

/** 打开快速登记：锁定当前位置，重置表单字段。 */
function openQuickAdd() {
  if (!selectedCode.value) {
    showToast('请先在左侧选中一个位置')
    return
  }
  quickLocationCode.value = selectedCode.value
  resetQuickForm()
  quickAddOpen.value = true
  // 展开当前位置，保证名称可在树中定位
  expanded.value = new Set([...expanded.value, selectedCode.value])
}

/** 重置快速登记表单（不清空登记位置）。 */
function resetQuickForm() {
  quick.value = {
    name: '', categoryId: '', qty: 1, brand: '', model: '', price: '',
    lowStock: '', targetStock: '', purchaseDate: '', expiryDate: '', warrantyDate: '',
    useYears: '', barcode: '', note: ''
  }
  quickUnitSelect.value = ''
  quickUnitCustom.value = ''
}

/** 保存并继续：在当前位置登记物品后清空表单，位置保持不变。 */
async function submitQuick() {
  if (!quickLocationCode.value) {
    showToast('请先选择登记位置')
    return
  }
  if (!quick.value.name.trim()) {
    showToast('请填写物品名称')
    return
  }
  if (!quick.value.categoryId) {
    showToast('请选择分类')
    return
  }
  if (!quickUnitValue.value) {
    showToast('请选择或填写单位')
    return
  }
  // 与新增物品页一致：到期日不能早于购买日期
  if (quick.value.purchaseDate && quick.value.expiryDate && quick.value.expiryDate < quick.value.purchaseDate) {
    showToast('到期日不能早于购买日期')
    return
  }
  const numOrNull = (v: string): number | undefined =>
    v === '' || v == null ? undefined : (Number.isFinite(Number(v)) ? Number(v) : undefined)
  savingQuick.value = true
  try {
    await itemApi.create({
      name: quick.value.name.trim(),
      categoryId: Number(quick.value.categoryId),
      brand: quick.value.brand.trim() || undefined,
      model: quick.value.model.trim() || undefined,
      qty: Number(quick.value.qty) || 0,
      unit: quickUnitValue.value,
      locationCode: quickLocationCode.value,
      price: numOrNull(quick.value.price),
      lowStock: numOrNull(quick.value.lowStock),
      targetStock: numOrNull(quick.value.targetStock),
      purchaseDate: quick.value.purchaseDate || undefined,
      expiryDate: quick.value.expiryDate || undefined,
      warrantyDate: quick.value.warrantyDate || undefined,
      useYears: numOrNull(quick.value.useYears),
      barcode: quick.value.barcode.trim() || undefined,
      note: quick.value.note.trim() || undefined
    })
    showToast(`已登记到 ${quickLocationName.value || quickLocationCode.value}，可继续添加`)
    // 位置不动，仅清空表单
    resetQuickForm()
    await loadItems()
    // 自定义单位录入成功后刷新候选
    const cfg = await systemApi.config()
    if (cfg['unit_options']) {
      const custom = cfg['unit_options'].split(',').map((s) => s.trim()).filter(Boolean)
      unitOptions.value = Array.from(new Set([...unitOptions.value, ...custom]))
    }
  } catch (e) {
    showToast((e as Error).message)
  } finally {
    savingQuick.value = false
  }
}

/** 下一位置：按当前树顺序切换到下一个位置，保持登记面板打开。 */
function goNextLocation() {
  const list = flat.value
  if (!list.length) return
  const idx = list.findIndex((n) => n.code === (quickLocationCode.value || selectedCode.value))
  const next = list[idx + 1] || list[0]
  selectedCode.value = next.code
  quickLocationCode.value = next.code
  expanded.value = new Set([...expanded.value, next.code])
  showToast(`已切换到 ${next.name}`)
}

function openAddChild() {
  if (!selectedCode.value) return
  childName.value = ''
  addingChild.value = true
}

function addRootHint() {
  showToast('请先在左侧选中一个位置，再点“在此新增子位置”')
}

async function confirmAddChild() {
  if (!selectedCode.value || !childName.value.trim()) return
  savingChild.value = true
  try {
    const created = await locationApi.create(selectedCode.value, childName.value.trim())
    tree.value = await locationApi.tree()
    expanded.value = new Set([...expanded.value, selectedCode.value])
    selectedCode.value = created.code
    addingChild.value = false
    showToast(`已创建 ${created.code}`)
  } catch (e) {
    showToast((e as Error).message)
  } finally {
    savingChild.value = false
  }
}

function openCount(it: Item) {
  countItem.value = it
  countValue.value = Number(it.qty)
  countOpen.value = true
}

async function submitCount() {
  if (!countItem.value) return
  savingCount.value = true
  try {
    await itemApi.adjustStock(countItem.value.id, { qtyAfter: Number(countValue.value), note: '按位置盘点' })
    countOpen.value = false
    showToast('盘点完成')
    await loadItems()
  } catch (e) {
    showToast((e as Error).message)
  } finally {
    savingCount.value = false
  }
}

async function removeItem(it: Item) {
  try {
    await showConfirmDialog({ title: '删除物品', message: `确认删除「${it.name}」？` })
    await itemApi.archive(it.id)
    showToast('已删除')
    await loadItems()
  } catch (e) {
    if (e !== 'cancel' && e instanceof Error) showToast(e.message)
  }
}

async function loadItems() {
  try {
    const res = await itemApi.list({ page: 1, size: 200 })
    allItems.value = res.items
  } catch (e) {
    showToast((e as Error).message)
  }
}

onMounted(async () => {
  try {
    // 并行载入位置树、分类与配置（含单位候选项）
    const [locTree, cats, cfg] = await Promise.all([
      locationApi.tree(), systemApi.categories(), systemApi.config()
    ])
    tree.value = locTree
    categories.value = cats
    if (cfg['unit_options']) {
      const custom = cfg['unit_options'].split(',').map((s) => s.trim()).filter(Boolean)
      unitOptions.value = Array.from(new Set([...unitOptions.value, ...custom]))
    }
    // 默认展开前三层，便于直接看到常用位置
    const open = new Set<string>()
    const walk = (nodes: LocationNode[], depth: number) => {
      for (const n of nodes) {
        if (depth < 3 && n.children?.length) open.add(n.code)
        if (n.children?.length) walk(n.children, depth + 1)
      }
    }
    walk(tree.value, 0)
    expanded.value = open
  } catch (e) {
    showToast((e as Error).message)
  }
  await loadItems()
  // 支持从物品台账带参数跳转：?code=位置编码&item=物品id
  await applyRouteQuery()
})
</script>

<style scoped>
/* 物品列表：桌面两列；平板/窄屏自动落为单列，避免卡片过窄导致数量与按钮溢出 */
.loc-items {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}

.loc-items-mobile {
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 14px;
}

/* 平板或容器较窄时，单列显示，卡片有足够宽度放名称、编码、数量与操作按钮 */
@media (max-width: 1180px) {
  .loc-items {
    grid-template-columns: minmax(0, 1fr);
  }
}

/* 按物品找位置：查询结果列表 */
.find-box {
  padding-bottom: 10px;
  border-bottom: 1px dashed var(--line);
}

.find-results {
  margin-top: 8px;
  max-height: 230px;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.find-result {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  padding: 7px 9px;
  border: 1px solid var(--line);
  border-radius: 9px;
  background: #fff;
  cursor: pointer;
  text-align: left;
  width: 100%;
  min-width: 0;
}

.find-result:hover,
.find-result.active {
  border-color: var(--brand);
  background: var(--brand-soft);
}

.find-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--text);
  max-width: 100%;
  overflow-wrap: anywhere;
}

.find-path {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  font-size: 12px;
  color: var(--brand-dark);
  max-width: 100%;
  overflow-wrap: anywhere;
}

/* 右侧标题下的完整中文路径 */
.loc-breadcrumb {
  font-size: 12.5px;
  color: var(--brand-dark);
}

/* 定位高亮：从台账或搜索结果定位到该物品时突出显示 */
.item-card-focus {
  border-color: var(--brand);
  box-shadow: 0 0 0 3px var(--brand-soft);
}

/* 快速登记面板内的下拉/输入框样式 */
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
</style>
