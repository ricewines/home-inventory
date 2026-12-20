/** 录入辅助纯函数：单价/速率计算器与数值解析，独立成模块便于单元测试。 */

/** 单价 = 总价 ÷ 数量；任一为空、非数字或非正数时返回 null。 */
export function calcUnitPrice(total: number | string, count: number | string): number | null {
  const t = Number(total)
  const c = Number(count)
  if (!Number.isFinite(t) || !Number.isFinite(c) || t <= 0 || c <= 0) return null
  return t / c
}

/** 消耗速率 R = 消耗量 ÷ 天数；任一为空、非数字或非正数时返回 null。 */
export function calcDailyRate(qty: number | string, days: number | string): number | null {
  const q = Number(qty)
  const d = Number(days)
  if (!Number.isFinite(q) || !Number.isFinite(d) || q <= 0 || d <= 0) return null
  return q / d
}

/** 预计可用天数 = floor(现有数量 ÷ 日耗速率)；速率无效或非正时返回 '-'。 */
export function daysLeftFromRate(qty: number, rate: number | null | undefined): number | '-' {
  if (!rate || rate <= 0 || !Number.isFinite(rate)) return '-'
  return Math.floor(qty / rate)
}

/** 字符串转数字：空串或非数字返回 null，用于表单提交。 */
export function toNumberOrNull(v: string): number | null {
  const s = String(v ?? '').trim()
  if (!s) return null
  const n = Number(s)
  return Number.isFinite(n) ? n : null
}

/**
 * 简易计算器：对两个操作数做四则运算，不使用 eval，保证安全。
 * 运算符支持 + - * / （界面上 × ÷ 会先映射为 * /）。除数为 0 返回 null。
 */
export function calcBinary(a: number, op: '+' | '-' | '*' | '/', b: number): number | null {
  // 非有限数直接返回 null
  if (!Number.isFinite(a) || !Number.isFinite(b)) return null
  // 按运算符分支计算
  if (op === '+') return a + b
  if (op === '-') return a - b
  if (op === '*') return a * b
  // 除法：除数为 0 视为无效
  if (op === '/') return b === 0 ? null : a / b
  return null
}

/** 将计算结果格式化为展示文本：整数不带小数点，小数最多保留 6 位。 */
export function formatCalcResult(n: number | null): string {
  if (n === null || !Number.isFinite(n)) return '错误'
  // 整数直接返回字符串
  if (Number.isInteger(n)) return String(n)
  // 小数保留最多 6 位并去掉末尾多余的 0
  return String(Number(n.toFixed(6)))
}
