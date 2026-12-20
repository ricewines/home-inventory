import { describe, expect, it } from 'vitest'
import {
  isQuietHour, parseMinutes, pickNewReminders, reminderBody, reminderTitle
} from '@/utils/notify'
import type { Reminder } from '@/types'

describe('站内提醒通知工具', () => {
  it('解析 HH:mm 格式时间', () => {
    expect(parseMinutes('22:00')).toBe(1320)
    expect(parseMinutes('8:05')).toBe(485)
    expect(parseMinutes('00:00')).toBe(0)
  })

  it('非法时间格式返回 null', () => {
    expect(parseMinutes('')).toBeNull()
    expect(parseMinutes('25:00')).toBeNull()
    expect(parseMinutes('12:60')).toBeNull()
    expect(parseMinutes('abc')).toBeNull()
    expect(parseMinutes(undefined)).toBeNull()
  })

  it('跨天免打扰时段 22:00-08:00 判断正确', () => {
    const at = (h: number, m = 0) => new Date(2026, 11, 20, h, m)
    expect(isQuietHour('22:00-08:00', at(23))).toBe(true)
    expect(isQuietHour('22:00-08:00', at(3))).toBe(true)
    expect(isQuietHour('22:00-08:00', at(8))).toBe(false)
    expect(isQuietHour('22:00-08:00', at(12))).toBe(false)
    expect(isQuietHour('22:00-08:00', at(22))).toBe(true)
  })

  it('普通时段与非法配置判断正确', () => {
    const at = (h: number, m = 0) => new Date(2026, 11, 20, h, m)
    expect(isQuietHour('09:00-18:00', at(10))).toBe(true)
    expect(isQuietHour('09:00-18:00', at(18))).toBe(false)
    expect(isQuietHour('', at(10))).toBe(false)
    expect(isQuietHour('bad', at(10))).toBe(false)
    expect(isQuietHour('25:00-26:00', at(10))).toBe(false)
    expect(isQuietHour('10:00-10:00', at(10))).toBe(true)
  })

  it('筛选待处理且未通知过的提醒', () => {
    const list: Reminder[] = [
      { id: 1, itemId: 11, type: 'predicted_restock', level: 'warn', status: 'pending' },
      { id: 2, itemId: 12, type: 'expiry', level: 'urgent', status: 'handled' },
      { id: 3, itemId: 13, type: 'expiry', level: 'warn', status: 'pending' }
    ]
    expect(pickNewReminders(list, new Set([1]), false).map((r) => r.id)).toEqual([3])
    expect(pickNewReminders(list, new Set(), false).map((r) => r.id)).toEqual([1, 3])
  })

  it('免打扰时段不弹桌面通知', () => {
    const list: Reminder[] = [
      { id: 1, itemId: 11, type: 'low_stock', level: 'warn', status: 'pending' }
    ]
    expect(pickNewReminders(list, new Set(), true)).toEqual([])
  })

  it('提醒标题与正文格式化', () => {
    expect(reminderTitle('predicted_restock')).toBe('预测采购提醒')
    expect(reminderTitle('unknown_type')).toBe('库存提醒')
    expect(reminderBody({ id: 1, itemId: 7, type: 'expiry', level: 'warn', status: 'pending', dueDate: '2026-12-25' }))
      .toBe('临期提醒（2026-12-25） · 物品 #7')
    expect(reminderBody({ id: 2, itemId: 8, type: 'low_stock', level: 'warn', status: 'pending' }))
      .toBe('低库存提醒 · 物品 #8')
  })
})
