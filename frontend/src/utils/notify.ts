/** 站内提醒通知纯函数：免打扰时段判断、待提醒筛选与文案格式化，独立成模块便于单元测试。 */
import type { Reminder } from '@/types'

/** 提醒类型到中文标题的映射；未知类型统一兜底为「库存提醒」。 */
const TITLES: Record<string, string> = {
  expiry: '临期提醒',
  low_stock: '低库存提醒',
  warranty: '保修到期提醒',
  loan_overdue: '借出逾期提醒',
  predicted_restock: '预测采购提醒'
}

/** 将 "HH:mm" 格式时间转为当天分钟数；格式非法时返回 null。 */
export function parseMinutes(hhmm: string | undefined | null): number | null {
  // 只接受 H:mm 或 HH:mm，避免误解析其他配置文本
  const m = /^(\d{1,2}):(\d{2})$/.exec((hhmm || '').trim())
  // 不匹配格式直接返回空
  if (!m) return null
  // 解析小时与分钟并校验取值范围
  const h = Number(m[1])
  const min = Number(m[2])
  if (h > 23 || min > 59) return null
  // 换算为从零点起的分钟数
  return h * 60 + min
}

/** 判断给定时刻是否落在免打扰时段，支持 "22:00-08:00" 跨天区间。 */
export function isQuietHour(range: string | undefined | null, now: Date = new Date()): boolean {
  // 未配置免打扰时段时视为不静默
  if (!range) return false
  // 按短横线拆出起止时间，格式不对直接视为未配置
  const parts = range.split('-')
  if (parts.length !== 2) return false
  // 解析起止分钟数，任一失败视为未配置
  const start = parseMinutes(parts[0])
  const end = parseMinutes(parts[1])
  if (start === null || end === null) return false
  // 当前时刻换算为分钟数
  const cur = now.getHours() * 60 + now.getMinutes()
  // 起止相同表示全天静默
  if (start === end) return true
  // 跨天区间：当前时刻 >= 起点，或早于终点
  if (start > end) return cur >= start || cur < end
  // 普通区间：起点 <= 当前时刻 < 终点
  return cur >= start && cur < end
}

/** 从提醒列表中筛出待处理且尚未通知过的项；静默时段返回空数组（提醒仍进看板）。 */
export function pickNewReminders(reminders: Reminder[], notifiedIds: Set<number>, quiet: boolean): Reminder[] {
  // 静默时段不弹桌面通知，等待下次轮询再判断
  if (quiet) return []
  // 只保留未处理且未通知过的提醒（未读优先不重复打扰）
  return reminders.filter((r) => r.status === 'pending' && !notifiedIds.has(r.id))
}

/** 生成桌面通知标题：按提醒类型映射，未知类型兜底。 */
export function reminderTitle(type: string): string {
  // 查表取中文标题，没有则使用通用兜底
  return TITLES[type] || '库存提醒'
}

/** 生成通知正文：包含到期日与物品编号，便于用户定位。 */
export function reminderBody(r: Reminder): string {
  // 到期日为空时省略括号内容
  const due = r.dueDate ? `（${r.dueDate}）` : ''
  // 拼接标题、到期日与物品编号
  return `${reminderTitle(r.type)}${due} · 物品 #${r.itemId}`
}
