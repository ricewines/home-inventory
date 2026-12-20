<template>
  <!-- 右上角悬浮简易计算器：可展开/收起，四则运算，数字键盘 -->
  <div class="calc-fab">
    <!-- 收起时仅显示圆形按钮 -->
    <button
      v-if="!open"
      class="calc-trigger"
      type="button"
      title="简易计算器"
      @click="open = true"
    >
      <span style="font-size: 18px; font-weight: 700">算</span>
    </button>

    <!-- 展开后的计算器面板 -->
    <div v-else class="calc-card">
      <div class="calc-head">
        <b>简易计算器</b>
        <button class="icon-btn" type="button" @click="close"><van-icon name="cross" /></button>
      </div>
      <!-- 显示区：当前输入或计算结果 -->
      <div class="calc-display">{{ display }}</div>
      <!-- 键盘区：4x4 网格 -->
      <div class="calc-keys">
        <button v-for="k in keys" :key="k.label" type="button" :class="k.cls" @click="press(k.value)">
          {{ k.label }}
        </button>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { calcBinary, formatCalcResult, toNumberOrNull } from '@/utils/calc'

// 面板展开状态
const open = ref(false)
// 当前显示文本（数字或结果）
const current = ref('0')
// 上一个操作数
const previous = ref<number | null>(null)
// 待执行的运算符
const pendingOp = ref<'+' | '-' | '*' | '/' | null>(null)
// 是否等待新输入（按下运算符/等号后置 true）
const waitingForNew = ref(false)

// 键位定义：数字、运算符、功能键
const keys = [
  { label: 'C', value: 'C', cls: 'key-fn' },
  { label: '÷', value: '/', cls: 'key-op' },
  { label: '×', value: '*', cls: 'key-op' },
  { label: '⌫', value: 'BACK', cls: 'key-fn' },
  { label: '7', value: '7', cls: '' },
  { label: '8', value: '8', cls: '' },
  { label: '9', value: '9', cls: '' },
  { label: '-', value: '-', cls: 'key-op' },
  { label: '4', value: '4', cls: '' },
  { label: '5', value: '5', cls: '' },
  { label: '6', value: '6', cls: '' },
  { label: '+', value: '+', cls: 'key-op' },
  { label: '1', value: '1', cls: '' },
  { label: '2', value: '2', cls: '' },
  { label: '3', value: '3', cls: '' },
  { label: '=', value: '=', cls: 'key-eq' },
  { label: '0', value: '0', cls: '' },
  { label: '.', value: '.', cls: '' },
  { label: '00', value: '00', cls: '' }
]

// 显示文本：直接展示当前输入串
const display = computed(() => current.value)

// 收起面板并重置状态
function close() {
  open.value = false
  reset()
}

// 重置所有状态
function reset() {
  current.value = '0'
  previous.value = null
  pendingOp.value = null
  waitingForNew.value = false
}

// 处理按键
function press(value: string) {
  // 功能键：清空
  if (value === 'C') {
    reset()
    return
  }
  // 功能键：退格
  if (value === 'BACK') {
    current.value = current.value.length <= 1 ? '0' : current.value.slice(0, -1)
    return
  }
  // 运算符：+ - * /
  if (value === '+' || value === '-' || value === '*' || value === '/') {
    handleOperator(value)
    return
  }
  // 等号
  if (value === '=') {
    handleEquals()
    return
  }
  // 数字/小数点/双零
  handleDigit(value)
}

// 处理数字输入
function handleDigit(value: string) {
  // 等待新输入时先清空当前显示
  if (waitingForNew.value) {
    current.value = '0'
    waitingForNew.value = false
  }
  // 小数点：已含则忽略
  if (value === '.' && current.value.includes('.')) return
  // 前导 0 处理：输入非零数字时替换 0
  if (current.value === '0' && value !== '.' && value !== '00') {
    current.value = value
  } else if (value === '00') {
    // 双零仅在已有数字时追加
    if (current.value !== '0') current.value += '00'
  } else {
    current.value += value
  }
}

// 处理运算符：先执行上一个待定运算，再记录新运算符
function handleOperator(op: '+' | '-' | '*' | '/') {
  const value = toNumberOrNull(current.value)
  if (value === null) return
  // 若已有待定运算符，先算出累积结果
  if (pendingOp.value !== null && previous.value !== null) {
    const result = calcBinary(previous.value, pendingOp.value, value)
    if (result === null) {
      current.value = '错误'
      previous.value = null
      pendingOp.value = null
      return
    }
    previous.value = result
    current.value = formatCalcResult(result)
  } else {
    previous.value = value
  }
  pendingOp.value = op
  waitingForNew.value = true
}

// 处理等号：执行待定运算并清除运算符
function handleEquals() {
  if (pendingOp.value === null || previous.value === null) return
  const value = toNumberOrNull(current.value)
  if (value === null) return
  const result = calcBinary(previous.value, pendingOp.value, value)
  current.value = formatCalcResult(result)
  previous.value = null
  pendingOp.value = null
  waitingForNew.value = true
}
</script>

<style scoped>
.calc-fab {
  position: fixed;
  right: 18px;
  top: 68px;
  z-index: 1000;
}

.calc-trigger {
  width: 46px;
  height: 46px;
  border-radius: 50%;
  border: none;
  background: var(--primary, #1f7a5c);
  color: #fff;
  box-shadow: 0 3px 12px rgba(0, 0, 0, 0.25);
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
}

.calc-card {
  width: 220px;
  padding: 12px;
  border-radius: 14px;
  background: #fff;
  box-shadow: 0 6px 24px rgba(0, 0, 0, 0.25);
  border: 1px solid var(--line, #e0e6e2);
}

.calc-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
  font-size: 13px;
}

.calc-display {
  height: 44px;
  line-height: 44px;
  text-align: right;
  padding: 0 10px;
  font-size: 20px;
  font-weight: 700;
  font-family: monospace;
  background: #f4f8f6;
  border-radius: 8px;
  margin-bottom: 8px;
  overflow: hidden;
}

.calc-keys {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 6px;
}

.calc-keys button {
  height: 38px;
  border: 1px solid var(--line, #e0e6e2);
  border-radius: 8px;
  background: #fff;
  font-size: 15px;
  cursor: pointer;
}

.calc-keys .key-op {
  background: var(--primary-soft, #e8f3ee);
  color: var(--primary, #1f7a5c);
}

.calc-keys .key-fn {
  background: #f4f8f6;
  color: #6d7f77;
}

.calc-keys .key-eq {
  grid-row: span 2;
  background: var(--primary, #1f7a5c);
  color: #fff;
  border: none;
}
</style>
