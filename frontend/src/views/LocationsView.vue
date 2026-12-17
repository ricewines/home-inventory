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
      <!-- 左侧位置树 -->
      <div class="card loc-tree-card">
        <van-field
          v-model="treeKeyword"
          placeholder="搜索位置名 / 编码"
          left-icon="search"
          clearable
          style="margin-bottom: 8px; background: #f4f8f6; border-radius: 10px; padding: 6px 10px"
        />
        <div v-if="filteredTree.length === 0" class="empty">没有匹配的位置</div>
        <template v-for="n in filteredTree" :key="n.code">
          <div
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
              <div class="muted" style="margin-top: 3px">共 {{ currentItems.length }} 件物品</div>
            </div>
            <div class="row wrap" style="gap: 8px">
              <van-button size="small" type="primary" plain icon="plus" :disabled="!selectedCode" @click="openAddChild">
                在此新增子位置
              </van-button>
              <van-button size="small" type="primary" @click="$router.push('/items/new')">登记物品</van-button>
            </div>
          </div>

          <div v-if="addingChild" class="calc-panel" style="margin-top: 12px">
            <div class="muted">在「{{ selectedNode?.name }}」下新增（自动分配下一级编码）：</div>
            <div class="row" style="gap: 8px">
              <van-field v-model="childName" placeholder="子位置名称，如：吊柜" style="flex: 1" />
              <van-button size="small" type="primary" :loading="savingChild" @click="confirmAddChild">添加</van-button>
              <van-button size="small" plain @click="addingChild = false">取消</van-button>
            </div>
          </div>
        </div>

        <div v-if="currentItems.length === 0" class="empty">
          该位置下暂时没有物品。
        </div>
        <div v-else :class="app.device === 'mobile' ? 'loc-items-mobile' : 'loc-items'">
          <div v-for="it in currentItems" :key="it.id" class="item-card">
            <div class="row-between" style="align-items: flex-start">
              <div>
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
            <div class="row" style="gap: 8px">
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
import { computed, onMounted, ref } from 'vue'
import { showConfirmDialog, showToast } from 'vant'
import { itemApi, locationApi } from '@/api'
import { useAppStore } from '@/stores/app'
import type { Item, LocationNode } from '@/types'

const app = useAppStore()

const tree = ref<LocationNode[]>([])
const allItems = ref<Item[]>([])
const treeKeyword = ref('')
const selectedCode = ref('')
const expanded = ref<Set<string>>(new Set())

const addingChild = ref(false)
const childName = ref('')
const savingChild = ref(false)

const countOpen = ref(false)
const countItem = ref<Item | null>(null)
const countValue = ref(0)
const savingCount = ref(false)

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
    tree.value = await locationApi.tree()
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
})
</script>

<style scoped>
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
</style>
