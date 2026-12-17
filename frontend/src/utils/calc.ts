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
